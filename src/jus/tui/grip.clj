(ns jus.tui.grip
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.java.io :as io]
            [clojure.string :as str])
  (:import (java.io IOException)
           (java.net BindException InetSocketAddress ServerSocket)))

(def ^:private host "127.0.0.1")

(defn- port-available? [port]
  (try
    (with-open [socket (ServerSocket.)]
      (.bind socket (InetSocketAddress. host port))
      true)
    (catch BindException _ false)))

(defn- await-startup [{:keys [err]} url]
  (let [startup (promise)]
    ;; Grip reports its listening address after binding. Keep draining its log
    ;; after startup so browser requests cannot fill the subprocess pipe.
    (doto (Thread.
           (fn []
             (try
               (with-open [reader (io/reader err)]
                 (doseq [line (line-seq reader)]
                   (when (str/includes? line (str "Running on " url))
                     (deliver startup :ready))))
               (catch IOException _)
               (finally (deliver startup :exited)))))
      (.setDaemon true)
      (.start))
    (deref startup 10000 :timeout)))

(defn open-preview!
  "Start a loopback Grip server for the README and open its URL in the browser."
  [readme-path open-url!]
  (let [grip (or (fs/which "grip")
                 (throw (ex-info (str "Grip is required for opening README in browser.\n"
                                      "Install grip and put it on your PATH.\n"
                                      "https://github.com/joeyespo/grip#installation")
                                 {})))
        readme (str (fs/absolutize readme-path))]
    (loop [port 6419]
      (when (> port 65535)
        (throw (ex-info "No port is available for the Grip preview." {})))
      (if-not (port-available? port)
        (recur (inc port))
        (let [address (str host ":" port)
              url (str "http://" address)
              server (process/process {:cmd [(str grip) readme address]
                                       :dir (fs/parent readme)
                                       :out :discard
                                       :shutdown process/destroy-tree})
              opened? (try
                        (case (await-startup server url)
                          :ready (if (open-url! url)
                                   true
                                   (throw (ex-info "Unable to open the README preview in your browser." {})))
                          :timeout (throw (ex-info "Grip timed out while starting the README preview." {}))
                          :exited false)
                        (catch Exception error
                          (process/destroy-tree server)
                          (throw error)))]
          (if opened?
            url
            (do
              (process/destroy-tree server)
              (if (port-available? port)
                (throw (ex-info "Grip exited before starting the README preview." {}))
                (recur (inc port))))))))))
