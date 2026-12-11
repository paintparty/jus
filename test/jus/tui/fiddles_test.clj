(ns jus.tui.fiddles-test
  (:require [babashka.fs :as fs]
            [charm.message :as msg]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [jus.tui.config :as config]
            [jus.tui.core :as core]
            [jus.tui.fiddles :as fiddles])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileTime)))

(defn- temporary [f]
  (let [root (fs/real-path (fs/create-temp-dir {:prefix "jus-fiddles-"}))]
    (try (f root) (finally (fs/delete-tree root)))))

(defn- event [state key]
  (binding [core/*skip-flash* true]
    (core/update-fn state (msg/key-press key))))

(defn- complete [[state command]]
  (if command (core/update-fn state ((:fn command))) [state nil]))

(defn- named [configuration name]
  (-> (core/project-wizard-state configuration)
      (assoc :template-idx 2 :step :project-name)
      (assoc-in [:project-name :value] name)))

(deftest names-and-destinations
  (doseq [name ["" " " "." ".." "a/b" "a\\b" (str "a" \u0000)]]
    (is (some? (fiddles/name-error name))))
  (is (nil? (fiddles/name-error "My experiment")))
  (is (= "~/jus/fiddles" (config/fiddle-dir {})))
  (is (str/ends-with? (core/output-path (named {} "demo")) "/jus/fiddles/demo"))
  (is (str/ends-with? (core/output-path (named {:tui {:projects {:fiddle-dir "relative"}}} "demo"))
                     "/relative/demo")))

(deftest creation-is-minimal-and-never-overwrites
  (temporary
   (fn [root]
     (let [target (str (fs/path root "nested" "demo"))
           scratch-path (str (fs/path target "scratch.clj"))]
       (fiddles/create! target)
       (is (= #{"deps.edn" "scratch.clj"} (set (map #(str (fs/file-name %)) (fs/list-dir target)))))
       (is (= {:paths ["."]} (edn/read-string (slurp (str (fs/path target "deps.edn"))))))
       (let [scratch (slurp scratch-path)]
         (is (str/starts-with? scratch "(ns scratch)\n\n;; This is a comment\n(defn fizz-buzz\n"))
         (is (thrown? Exception (fiddles/create! target)))
         (is (= scratch (slurp scratch-path))))
       (spit (str (fs/path root "file")) "keep")
       (is (thrown? Exception (fiddles/create! (str (fs/path root "file")))))
       (is (= "keep" (slurp (str (fs/path root "file")))))
       (with-redefs [clojure.core/spit (fn [& _] (throw (ex-info "Write failed" {})))]
         (is (thrown? Exception (fiddles/create! (str (fs/path root "failed"))))))
       (is (not (fs/exists? (fs/path root "failed"))))))))

(deftest registration-preserves-config-and-checks-concurrent-changes
  (temporary
   (fn [root]
     (let [path (fs/path root "config.edn")
           target (fiddles/create! (str (fs/path root "demo")))
           source "; keep this comment\n{:other 42 :tui {:projects {:paths [\"/ordinary\"]}}}"]
       (spit (str path) source)
       (let [saved (config/add-fiddle! path target source)]
         (is (= [target] (config/fiddle-paths saved)))
         (is (= ["/ordinary"] (config/project-paths saved)))
         (is (= 42 (:other saved)))
         (is (str/includes? (slurp (str path)) "; keep this comment")))
       (is (thrown? Exception (config/add-fiddle! path target source)))
       (config/add-fiddle! path target (config/update-source path))
       (is (= [target] (config/fiddle-paths (config/load-config path))))))))

(deftest wizard-confirms-and-retries-registration-only
  (temporary
   (fn [root]
     (let [path (fs/path root "config.edn")
           configuration {:tui {:projects {:fiddle-dir (str root)}}}]
       (with-redefs [config/global-config-path (constantly path)]
         (let [[confirm _] (event (named configuration "demo") :enter)
               [back _] (event confirm :escape)
               [failed _] (with-redefs [config/add-fiddle! (fn [& _] (throw (ex-info "Save failed" {})))]
                            (event confirm :enter))
               target (:created-fiddle failed)]
           (is (= :fiddle-confirm (:step confirm)))
           (is (= :project-name (:step back)))
           (is (str/includes? (core/view confirm) "/demo"))
           (is (str/includes? (:error failed) "Created but not saved"))
           (spit (str (fs/path target "scratch.clj")) "user edit")
           (let [[saved _] (event failed :enter)]
             (is (:success-pause saved))
             (is (= "user edit" (slurp (str (fs/path target "scratch.clj"))))))
           (is (= [target] (config/fiddle-paths (config/load-config path))))))))))

(deftest browser-defaults-ordering-viewer-and-refresh
  (temporary
   (fn [root]
     (let [a (fiddles/create! (str (fs/path root "alpha")))
           b (fiddles/create! (str (fs/path root "beta")))
           path (fs/path root "config.edn")
           missing (str (fs/path root "missing"))
           configuration {:tui {:projects {:paths [a] :fiddle-paths [a b missing]}}}]
       (Files/setLastModifiedTime (fs/path a "scratch.clj") (FileTime/fromMillis (+ (System/currentTimeMillis) 10000)))
       (is (= [a b missing] (mapv :path (fiddles/catalog [b missing a]))))
       (spit (str (fs/path a "scratch.clj")) (str/join "\n" (map #(str "line " %) (range 100))))
       (spit (str path) (pr-str configuration))
       (with-redefs [config/global-config-path (constantly path)]
         (let [initial (assoc (core/main-menu-state {}) :menu-idx (.indexOf (core/main-menu-choices) :projects))
               [dashboard _] (complete (event initial :enter))
               [listed _] (event dashboard :enter)
               [viewer _] (event listed :enter)
               [end _] (event viewer :end)
               [back _] (event end :escape)
               [refreshed _] (complete (event back "r"))]
           (is (= 0 (:menu-idx dashboard)))
           (is (str/includes? (core/strip-ansi (core/view dashboard)) "> Browse fiddles"))
           (is (= :fiddles (:step listed)))
           (is (= :fiddle-view (:step viewer)))
           (is (str/includes? (core/view end) "line 99"))
           (is (= :fiddles (:step back)))
           (is (= :fiddles (:step refreshed)))
           (is (= :projects (:step (first (event back :escape))))))
         (let [listed (assoc (core/main-menu-state configuration) :step :fiddles
                             :fiddle-catalog (fiddles/catalog [missing]) :menu-idx 0)]
           (is (str/includes? (:error (first (event listed :enter))) "unavailable")))
         (fs/delete (fs/path a "scratch.clj"))
         (let [listed (assoc (core/main-menu-state configuration) :step :fiddles
                             :fiddle-catalog (fiddles/catalog [a]) :menu-idx 0)
               [viewer _] (event listed :enter)]
           (is (str/includes? (core/view viewer) "Unable to read scratch.clj"))))))))
