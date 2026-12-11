(ns jus.tui.fiddles
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [jus.tui.projects :as projects])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(defn name-error [value]
  (when (or (str/blank? value) (#{"." ".."} value)
            (re-find #"[/\\\x00]" value))
    "Enter a nonblank single directory name (no path separators)."))

(defn create! [target]
  (let [path (fs/path target)]
    (Files/createDirectories (.getParent path) (make-array FileAttribute 0))
    ;; Atomic reservation refuses existing directories, files, and symlinks.
    (Files/createDirectory path (make-array FileAttribute 0))
    (try
      (spit (str (.resolve path "deps.edn")) "{:paths [\".\"]}\n")
      (spit (str (.resolve path "scratch.clj"))
            (str "(ns scratch)\n\n"
                 ";; This is a comment\n"
                 "(defn fizz-buzz\n"
                 "  [n]\n"
                 "  (cond\n"
                 "    (zero? (mod n (* 5 3)))\n"
                 "    \"FizzBuzz\"\n\n"
                 "    (zero? (mod n 5))\n"
                 "    \"Buzz\"\n\n"
                 "    (zero? (mod n 3))\n"
                 "    \"Fizz\"\n\n"
                 "    :else n))\n"))
      (projects/canonical-path target)
      (catch Exception error
        (doseq [file ["scratch.clj" "deps.edn"]]
          (Files/deleteIfExists (.resolve path file)))
        (Files/deleteIfExists path)
        (throw error)))))

(defn catalog [paths]
  (->> paths (map projects/project) (reduce #(assoc %1 (:path %2) %2) {}) vals
       (sort-by (juxt #(- (long (or (:modified-at %) 0)))
                      #(str/lower-case (:label %)) :path)) vec))
