(ns jus.tui.terminal
  "Open project directories in tabs of the terminal hosting Jus."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]))

(def ^:private ghostty-tab-script
  "on run argv
     set projectPath to item 1 of argv
     with timeout of 30 seconds
       tell application id \"com.mitchellh.ghostty\"
         if not (exists front window) then error \"Open a Ghostty window first.\"
         set win to front window
         set cfg to new surface configuration
         set initial working directory of cfg to projectPath
         new tab in win with configuration cfg
       end tell
     end timeout
   end run")

(defn open-tab!
  "Open a shell in path in a new tab of the current Ghostty window."
  [path]
  (when-not (and path (fs/directory? path))
    (throw (ex-info "The project directory is unavailable." {})))
  (when-not (and (= "Mac OS X" (System/getProperty "os.name"))
                 (or (= "ghostty" (System/getenv "TERM_PROGRAM"))
                     (= "xterm-ghostty" (System/getenv "TERM"))))
    (throw (ex-info "Opening a terminal tab requires Ghostty 1.3 or newer on macOS." {})))
  ;; The project path is an argument to the script, so punctuation in it stays literal.
  (let [{:keys [exit err]} (process/sh {:in ghostty-tab-script :out :string :err :string}
                                      "/usr/bin/osascript" "-" (str (fs/absolutize path)))]
    (when-not (zero? exit)
      (throw (ex-info (if (str/includes? err "(-1743)")
                        "Allow Ghostty automation in System Settings → Privacy & Security → Automation."
                        (str "Ghostty could not open a tab. " (str/trim err)))
                      {:exit exit})))))
