(ns jus.tui.news.ui
  "Channel navigation and scrollable readers, with no archive I/O."
  (:require [charm.ansi.width :as ansi-width]
            [charm.message :as msg]
            [charm.program :as program]
            [clojure.string :as str]
            [jus.tui.content :as content]
            [jus.tui.news.archive :as archive]
            [jus.tui.footer :as footer]
            [jus.tui.style :as style])
  (:import (java.net URI)
           (java.time ZoneId)
           (java.time.format DateTimeFormatter)
           (java.util Locale)))

(def steps #{:news-channels :news-reader})

(def ^:private post-date-format
  (DateTimeFormatter/ofPattern "MMM d, yyyy 'at' h:mm a z" Locale/ENGLISH))

(defn- post-date [timestamp]
  (.format (.withZone post-date-format (ZoneId/systemDefault)) timestamp))

(defn- slack-link-lines [{:keys [desktop web]} width]
  (if desktop
    (let [arrow (if @style/windows-10? ">" "↗")
          app-label (str "View in Slack" arrow)
          web-label (str "Web" arrow)
          separator " · "]
      (if (<= (ansi-width/string-width (str app-label separator web-label)) width)
        [(str (style/hyperlink app-label desktop) (style/secondary separator)
              (style/hyperlink web-label web))]
        ;; Wrap the labels before adding OSC 8 so each line closes its link.
        (into (mapv #(style/hyperlink % desktop) (style/helper-lines app-label width))
              (map #(style/hyperlink % web))
              (style/helper-lines web-label width))))
    [(style/secondary "Slack link unavailable")]))

(declare status-text)

(defn- height [state]
  (max 1 (- (:term-height state) 12
            (count (style/helper-lines (status-text state) (max 1 (- (:term-width state) 4)))))))

(defn- reader-padding [term-width]
  (cond
    (< term-width 12) 0
    (< term-width 40) 1
    (< term-width 60) 2
    :else 4))

(defn- overflow-row [inner-width padding arrow hidden]
  (let [prefix (str (apply str (repeat (min padding 2) " ")) arrow " " hidden)
        full-label (str prefix " more lines")
        label (if (<= (ansi-width/string-width full-label) inner-width)
                full-label
                (ansi-width/truncate prefix inner-width :tail ""))
        spaces (max 0 (- inner-width (ansi-width/string-width label)))]
    (str " " (style/sgr "2" "│") (style/secondary label)
         (apply str (repeat spaces " "))
         (style/sgr "2" "│"))))

(defn- dim-emoji [line]
  (str/replace line #"[\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}][\x{FE0E}\x{FE0F}\x{1F3FB}-\x{1F3FF}]*"
               style/dim))

(defn- destination-label [url]
  (if-let [url (archive/safe-url url)]
    (let [uri (URI. url)
          host (.getHost uri)
          path (remove str/blank? (str/split (.getRawPath uri) #"/"))
          fragment (.getRawFragment uri)
          label (cond
                  (not (str/blank? fragment)) fragment
                  (= 2 (count path)) (str/join "/" path)
                  (seq path) (last path)
                  :else host)]
      (ansi-width/truncate label 44 :tail "…"))
    url))

(defn- body-lines [text segments width]
  (if-not segments
    (style/helper-lines text width destination-label)
    (let [characters (mapcat (fn [{:keys [text url]}]
                               (let [url (when url (archive/safe-url url))
                                     text (if (= url text) (destination-label url) text)]
                                 (map #(vector % url) text))) segments)
          kind (fn [[c]] (cond (= c \newline) :newline
                               (Character/isWhitespace ^char c) :space
                               :else :word))
          groups (partition-by kind characters)
          render-piece (fn [piece]
                         (apply str (map (fn [run]
                                           (let [label (apply str (map first run))
                                                 url (second (first run))]
                                             (if url (style/hyperlink label url) label)))
                                         (partition-by second piece))))]
      (:lines
       (reduce (fn [state group]
                 (case (kind (first group))
                   :newline (reduce (fn [s _] (-> s (update :lines conj "")
                                                  (assoc :column 0 :space? false))) state group)
                   :space (assoc state :space? true)
                   :word (reduce (fn [{:keys [lines column space?]} piece]
                                   (let [gap (if (and space? (pos? column)) 1 0)
                                         wrap? (> (+ column gap (count piece)) width)
                                         prefix (if (and (pos? gap) (not wrap?)) " " "")
                                         rendered (str prefix (render-piece piece))]
                                     {:lines (if wrap? (conj lines rendered)
                                                 (update lines (dec (count lines)) str rendered))
                                      :column (+ (if wrap? 0 column) (count prefix) (count piece))
                                      :space? false}))
                                 state (partition-all width group))))
               {:lines [""] :column 0 :space? false} groups)))))

(defn reader-lines [state]
  (let [channel (:news-channel state)
        term-width (:term-width state)
        inner-width (max 0 (- term-width 4))
        available (- inner-width (reader-padding term-width) 1)
        width (max 1 (min 70 available))
        divider (style/secondary (apply str (repeat (max 0 (- available 3)) "─")))]
    (vec
     (mapcat
      (fn [[post-index {:keys [id timestamp author text segments url reactions]}]]
        (map-indexed
         (fn [index line] {:key [id index] :text (dim-emoji line)})
         (concat (when (pos? post-index) ["" divider ""])
                 (map style/bold (style/helper-lines (or author "Unknown author") width))
                 (style/helper-lines
                  (str (when (contains? (get-in state [:news :new-ids]) id) "NEW · ")
                       (post-date timestamp)) width)
                 (body-lines text segments width)
                 (slack-link-lines (archive/slack-links channel url) width)
                 (when (seq reactions) (style/helper-lines reactions width)))))
      (map-indexed vector (reverse (get-in state [:news :messages channel])))))))

(defn- reader-layout [state]
  (let [channel (:news-channel state)
        key [channel (:term-width state) (get-in state [:news :messages channel])
             (get-in state [:news :new-ids])]
        cached (:news-reader-layout state)]
    (if (= key (:key cached))
      cached
      (let [rows (reader-lines state)]
        {:key key :rows rows :lines (mapv :text rows)}))))

(defn prepare-reader
  "Keep the current channel layout in UI state across scroll events."
  [state]
  (if (= :news-reader (:step state))
    (assoc state :news-reader-layout (reader-layout state))
    (dissoc state :news-reader-layout)))

(defn- status-text [state]
  (let [news (:news state)
        error (if (= :news-reader (:step state))
                (get-in news [:errors (:news-channel state)])
                (seq (:errors news)))]
    (cond
      (:static? news) "Saved news snapshot · live fetching disabled"
      (:worker-error news) (:worker-error news)
      error "Archive unavailable; keeping cached posts. Will retry automatically."
      (:loading? news) "Loading recent posts…"
      (not news) "Loading recent posts…"
      :else "Last 7 days · refreshes at most every 30 minutes")))

(defn- page-text [state]
  (or (not-empty (:lines (reader-layout state)))
      [(cond
         (get-in state [:news :errors (:news-channel state)])
         "Posts are unavailable. Will retry automatically."
         (:static? (:news state)) "No saved posts for this channel."
         (not (contains? (get-in state [:news :ready]) (:news-channel state)))
         "Loading recent posts…"
         :else "No posts in the last 7 days.")]))

(defn- position [state capacity]
  (let [max-offset (max 0 (- (count (:lines (reader-layout state))) capacity))]
    {:offset (min max-offset (max 0 (or (:news-offset state) max-offset)))
     :max-offset max-offset}))

(defn page [state]
  (let [lines (page-text state)
        term-width (:term-width state)
        padding (reader-padding term-width)]
    (content/page-lines lines term-width (height state)
                        (or (:news-offset state) (count lines))
                        {:padding-start padding
                         :scrollbar? true
                         :render-overflow (partial overflow-row (max 0 (- term-width 4)) padding)})))

(defn preserve-position [old-state new-state]
  (if (and (= :news-reader (:step old-state)) (some? (:news-offset old-state)))
    (let [old-state (prepare-reader old-state)
          new-state (prepare-reader new-state)
          old-rows (get-in old-state [:news-reader-layout :rows])
          anchor (:key (get old-rows (:offset (position old-state (height old-state)))))
          new-rows (get-in new-state [:news-reader-layout :rows])
          index (first (keep-indexed #(when (= anchor (:key %2)) %1) new-rows))]
      (assoc new-state :news-offset (or index (:offset (position new-state (height new-state))))))
    new-state))

(defn update-screen [state message]
  (let [reader? (= :news-reader (:step state))
        channels (get-in state [:news :channels])
        capacity (height state)
        current (when reader? (position state capacity))
        offset (:offset current)
        move (fn [offset] [(assoc state :news-offset
                                  (let [next-offset (max 0 (min (:max-offset current) offset))]
                                    (when (< next-offset (:max-offset current)) next-offset))) nil])]
    (cond
      (msg/key-match? message "ctrl+c")
      [(assoc state :done? true :exit-code 130) program/quit-cmd]
      (msg/key-match? message :escape)
      [(if reader?
         (assoc state :step :news-channels)
         (assoc state :step :main-menu :menu-idx (or (:news-menu-idx state) 0))) nil]
      (and (not reader?) (seq channels) (msg/key-match? message "enter"))
      [(assoc state :step :news-reader :news-channel (nth channels (or (:news-index state) 0))
              :news-offset nil) nil]
      (msg/key-match? message :up)
      (if reader? (move (dec offset))
          [(update state :news-index #(max 0 (dec (or % 0)))) nil])
      (msg/key-match? message :down)
      (if reader? (move (inc offset))
          [(update state :news-index #(max 0 (min (dec (count channels)) (inc (or % 0))))) nil])
      (and reader? (or (msg/key-match? message " ") (msg/key-match? message :pgdown) (msg/key-match? message :page-down)))
      (move (+ offset capacity))
      (and reader? (or (msg/key-match? message :pgup) (msg/key-match? message :page-up))) (move (- offset capacity))
      (and reader? (msg/key-match? message :home)) (move 0)
      (and reader? (msg/key-match? message :end)) (move (:max-offset current))
      :else [state nil])))

(defn render [state render-list header]
  (let [reader? (= :news-reader (:step state))
        channels (get-in state [:news :channels])
        page (when reader? (page state))
        labels (mapv #(str "#" % " (" (count (get-in state [:news :messages %])) ")") channels)]
    (str header (style/italic "Newsfeed")
         (when reader? (str " / " (style/italic (str "#" (:news-channel state)))))
         "\n\n\n  " (if reader? (str "#" (:news-channel state)) "Newsfeed (Clojurians Slack)") "\n"
         (if reader? (:rendered page)
             (render-list labels (or (:news-index state) 0) (:term-width state) (height state)))
         "\n" (str/join "\n" (map #(str "  " %) (style/helper-lines (status-text state)
                                                                    (max 1 (- (:term-width state) 4)))))
         (footer/render (if reader?
                          "↑↓: scroll, Space/PgDn/PgUp: page, Esc: channels, Ctrl-C: quit"
                          "Enter: open, ↑↓: channels, Esc: back, Ctrl-C: quit"))
         "\n")))
