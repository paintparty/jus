(ns jus.tui.news.cache
  "Persistent news snapshots and a cross-process refresh reservation."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [jus.tui.news :as news])
  (:import (java.nio.channels FileChannel)
           (java.nio.file Files StandardCopyOption StandardOpenOption)
           (java.nio.file.attribute FileAttribute)
           (java.time Instant LocalDate)))

(defn default-path []
  (let [base (System/getenv "XDG_CACHE_HOME")]
    (fs/path (if (str/blank? base)
               (fs/path (System/getProperty "user.home") ".cache")
               base) "jus" "news.edn")))

(defn- decode [data channels now frozen?]
  (when-not (= 1 (:version data)) (throw (ex-info "Unknown news cache version" {})))
  (let [pages (into {} (map (fn [[channel date posts]]
                              [[channel (LocalDate/parse date)]
                               (mapv #(update % :timestamp (fn [v] (Instant/parse v))) posts)])
                            (:pages data)))]
    (-> (news/initial-state channels)
        (assoc :pages pages :ready (set (filter (set channels) (:ready data)))
               :last-attempt (some-> (:last-attempt data) Instant/parse)
               :last-refresh (some-> (:last-refresh data) Instant/parse))
        (news/expire (if frozen? (or (some-> (:last-refresh data) Instant/parse)
                                     (some-> (:last-attempt data) Instant/parse) now) now)))))

(defn load-cache
  ([path channels now] (load-cache path channels now false))
  ([path channels now frozen?]
  (try
    (if (and path (fs/exists? path))
      (decode (edn/read-string (slurp (str path))) channels now frozen?)
      (news/initial-state channels))
    (catch Exception _ (news/initial-state channels)))))

(defn- encode [state]
  {:version 1
   :last-attempt (some-> (:last-attempt state) str)
   :last-refresh (some-> (:last-refresh state) str)
   :ready (vec (:ready state))
   :pages (mapv (fn [[[channel date] posts]]
                  [channel (str date) (mapv #(update % :timestamp str) posts)])
                (:pages state))})

(defn- write-cache! [path state]
  (let [path (fs/path path)
        parent (.getParent (.toAbsolutePath path))]
    (Files/createDirectories parent (make-array FileAttribute 0))
    (let [tmp (Files/createTempFile parent ".news-" ".edn" (make-array FileAttribute 0))]
      (try
        (spit (str tmp) (pr-str (encode state)))
        (Files/move tmp path (into-array java.nio.file.CopyOption
                                         [StandardCopyOption/ATOMIC_MOVE StandardCopyOption/REPLACE_EXISTING]))
        (finally (Files/deleteIfExists tmp))))))

(defn- with-lock [path f]
  (let [path (fs/path path)
        lock-path (fs/path (str path ".lock"))]
    (Files/createDirectories (.getParent (.toAbsolutePath path)) (make-array FileAttribute 0))
    (with-open [channel (FileChannel/open lock-path (into-array java.nio.file.OpenOption
                                                                 [StandardOpenOption/CREATE StandardOpenOption/WRITE]))
                _lock (.lock channel)]
      (f))))

(defn reserve! [path channels now interval-ms]
  (with-lock path
    (fn []
      (let [state (load-cache path channels now)
            last-attempt (:last-attempt state)
            elapsed (if last-attempt (- (.toEpochMilli ^Instant now) (.toEpochMilli ^Instant last-attempt)) interval-ms)
            wait-ms (max 0 (- interval-ms elapsed))]
        (if (pos? wait-ms)
          {:state state :wait-ms wait-ms}
          (let [state (assoc state :last-attempt now)]
            (write-cache! path state)
            {:state state :wait-ms 0}))))))

(defn save! [path state]
  (with-lock path #(write-cache! path state)))
