(ns jus.tui.news-test
  (:require [charm.ansi.width :as ansi-width]
            [babashka.fs :as fs]
            [charm.message :as msg]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [jus.tui.config :as config]
            [jus.tui.core :as core]
            [jus.tui.news :as news]
            [jus.tui.news.archive :as archive]
            [jus.tui.news.cache :as cache]
            [jus.tui.news.runtime :as runtime]
            [jus.tui.news.ui :as ui]
            [jus.tui.style :as style])
  (:import (java.time Instant LocalDate)
           (java.util.concurrent LinkedBlockingQueue TimeUnit)))

(def now (Instant/parse "2026-11-16T12:00:00Z"))
(def day (LocalDate/parse "2026-11-15"))
(def fixture (slurp (io/resource "jus/tui/fixtures/news-day.html")))

(defn post [id timestamp]
  {:id id :channel "announcements" :timestamp (Instant/parse timestamp)
   :author "Alex" :text (str/join "\n" (repeat 10 (str "Post " id)))
   :url "https://clojurians-log.clojureverse.org/announcements/2026-11-15/1794770000.000001"})

(defn loaded-state [posts]
  (reduce #(news/apply-page %1 "announcements" %2 (if (= %2 day) posts []) now)
          (news/initial-state ["announcements"]) (news/dates now)))

(deftest archive-html-boundary
  (let [posts (archive/parse-day "announcements" day fixture)
        first-post (first posts)]
    (is (= 2 (count posts)))
    (is (= "Alex & Sam" (:author first-post)))
    (is (= (Instant/parse "2026-11-15T19:13:20.000001Z") (:timestamp first-post)))
    (is (= (str archive/base-url "/announcements/2026-11-15/1794770000.000001") (:id first-post)))
    (is (str/includes? (:text first-post) "Release notes"))
    (is (not (str/includes? (:text first-post) "https://example.org/release")))
    (is (some #(= {:text "Release notes" :url "https://example.org/release"} %) (:segments first-post)))
    (is (str/includes? (:text first-post) "(println \"hello\")"))
    (is (str/includes? (:text first-post) "After code."))
    (is (not (str/includes? (:text first-post) "🎉 3")))
    (is (= "🎉 3" (:reactions first-post)))
    (is (nil? (:reactions (second posts))))
    (is (not (str/includes? (:text (second posts)) "unwanted script")))
    (is (not (str/includes? (:text (second posts)) "javascript:"))))
  (is (= [] (archive/parse-day "announcements" day
                               (str "<title>2026-11-15 announcements | Clojure Slack Archive</title>"
                                    "<div class='clojurians-log_components_common__content_scroll'></div>"))))
  (is (thrown? Exception (archive/parse-day "announcements" day "max connections reached: 10")))
  (is (thrown? Exception (archive/parse-day "announcements" day
                                            (str/replace fixture "__timestamp_span" "__changed")))))

(deftest archive-links-render-as-linked-labels
  (let [article (first (archive/parse-day "announcements" day fixture))
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :term-width 30 :news (loaded-state [article]))]
    (with-redefs [style/hyperlinks-enabled? (constantly true)]
      (let [lines (map :text (ui/reader-lines state))
            rendered (str/join "\n" lines)
            plain (-> rendered
                      (str/replace #"\u001b\]8;;[^\u001b]*\u001b\\" "")
                      core/strip-ansi)]
        (is (str/includes? rendered "\u001b]8;;https://example.org/release"))
        (is (str/includes? plain "Release notes"))
        (is (not (str/includes? plain "https://example.org/release")))
        (is (every? #(<= (ansi-width/string-width %) 24) lines))))
    (with-redefs [style/hyperlinks-enabled? (constantly false)]
      (is (str/includes? (str/join "\n" (map :text (ui/reader-lines state))) "Release notes")))))

(deftest archive-bare-links-have-compact-labels
  (let [url "https://github.com/babashka/sci"
        article (first (archive/parse-day "announcements" day
                                          (str/replace fixture "Release notes</a>"
                                                       (str "Release notes</a> and <a href=\"" url "\">" url "</a>."))))
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :term-width 100 :news (loaded-state [article]))]
    (with-redefs [style/hyperlinks-enabled? (constantly true)]
      (is (some #(str/includes? (:text %) (style/hyperlink "babashka/sci" url))
                (ui/reader-lines state))))))

(deftest remote-text-and-channel-validation
  (is (= "hello" (archive/clean-text "\u001b]52;c;bad\u0007he\u001b[2Jllo\r")))
  (is (nil? (archive/safe-url "https://example.org/\u001b]52;c;bad")))
  (is (nil? (archive/safe-url "javascript:alert(1)")))
  (is (= {:channels ["announcements" "events"]}
         (config/news-settings {:tui {:news {:channels ["#announcements" "events" "announcements"]}}})))
  (doseq [settings [{:channels ["../../etc"]} {:channels "announcements"} :bad]]
    (let [cfg {:tui {:news settings :projects {:groups ['example]}}}]
      (is (seq (:error (config/news-settings cfg))))
      (is (= ['example] (config/groups cfg)))))
  (let [cfg {:tui {:news {:channels ["events"]}}}]
    (is (= {:channels ["events"]} (get-in (read-string (config/format-config cfg)) [:tui :news])))))

(deftest baseline-new-posts-expiration-and-recovery
  (let [old (post "old" "2026-11-15T01:00:00Z")
        fresh (post "fresh" "2026-11-15T02:00:00Z")
        initial (loaded-state [old old])
        refreshed (news/apply-page initial "announcements" day [old fresh fresh] now)]
    (is (= #{"announcements"} (:ready initial)))
    (is (empty? (:new-ids initial)))
    (is (= ["fresh" "old"] (map :id (get-in refreshed [:messages "announcements"]))))
    (is (= #{"fresh"} (:new-ids refreshed)))
    (is (= (select-keys refreshed [:messages :new-ids])
           (select-keys (news/apply-page refreshed "announcements" day [old fresh] now)
                        [:messages :new-ids])))
    (is (= 2 (count (news/requests refreshed now))))
    (is (empty? (:new-ids (news/expire refreshed (Instant/parse "2026-11-22T00:00:00Z")))))
    (is (empty? (get-in (news/expire refreshed (Instant/parse "2026-11-22T00:00:00Z"))
                        [:messages "announcements"])))
    (is (nil? (get-in (news/apply-page (assoc-in initial [:errors "announcements"] "offline")
                                       "announcements" day [old] now) [:errors "announcements"]))))
  (testing "midnight advances the UTC window and fetches the new day"
    (is (= [["announcements" (LocalDate/parse "2026-11-17")]
            ["announcements" (LocalDate/parse "2026-11-16")]]
           (news/requests (loaded-state []) (Instant/parse "2026-11-17T00:00:00Z")))))
  (is (>= (news/retry-delay 1 "1800") 1800000)))

(defn await-idle [service]
  (loop [remaining 15]
    (when (zero? remaining) (throw (ex-info "News worker never became idle" {})))
    (let [value (.poll ^LinkedBlockingQueue (:updates service) 2 TimeUnit/SECONDS)]
      (if (and (map? value) (false? (:loading? value))) value
          (recur (dec remaining))))))

(deftest worker-is-sequential-backs-off-and-stops
  (let [calls (atom [])
        service (runtime/start! ["announcements"] nil
                                {:now (constantly now) :request-gap-ms 0
                                 :fetch (fn [channel date _] (swap! calls conj [channel date]) [])})]
    (try
      (is (= #{"announcements"} (:ready (await-idle service))))
      (is (= 7 (count @calls)))
      (finally (runtime/stop! service)))
    (is (.isDaemon ^Thread (:worker service)))
    (is (not (.isAlive ^Thread (:worker service))))
    (is (nil? ((:fn (runtime/next-update-command service))))))
  (let [calls (atom 0)
        service (runtime/start! ["announcements" "events"] nil
                                {:now (constantly now) :request-gap-ms 0
                                 :fetch (fn [& _] (swap! calls inc)
                                          (throw (ex-info "Throttled" {:status 429 :retry-after "1800"})))})]
    (try
      (is (seq (:errors (await-idle service))))
      (is (= 1 @calls) "stop the batch after an error instead of hammering other days/channels")
      (finally (runtime/stop! service)))))

(deftest worker-cancels-pending-requests-and-releases-update-waiters
  (let [entered (promise)
        interrupted (promise)
        gate (promise)
        service (runtime/start! ["announcements"] nil
                                {:fetch (fn [& _]
                                          (deliver entered true)
                                          (try @gate
                                               (catch InterruptedException error
                                                 (deliver interrupted true)
                                                 (throw error))))})]
    (try
      (is (= true (deref entered 2000 false)))
      (runtime/stop! service)
      (is (= true (deref interrupted 2000 false)))
      (is (nil? ((:fn (runtime/next-update-command service)))))
      (finally (runtime/stop! service)))))

(deftest one-malformed-channel-does-not-block-other-subscriptions
  (let [calls (atom [])
        service (runtime/start! ["announcements" "events"] nil
                                {:now (constantly now) :request-gap-ms 0
                                 :fetch (fn [channel date _]
                                          (swap! calls conj [channel date])
                                          (if (= channel "announcements")
                                            (throw (ex-info "Changed HTML" {:type :archive-format}))
                                            []))})]
    (try
      (let [snapshot (await-idle service)]
        (is (= #{"events"} (:ready snapshot)))
        (is (= #{"announcements"} (set (keys (:errors snapshot))))))
      (is (= 1 (count (filter #(= "announcements" (first %)) @calls))))
      (is (= 7 (count (filter #(= "events" (first %)) @calls))))
      (finally (runtime/stop! service)))))

(deftest dashboard-config-reloads-do-not-change-active-news-subscriptions
  (let [cfg {:tui {:news {:channels ["events"]}}}
        disabled (assoc (core/main-menu-state {}) :global-config cfg)
        enabled (assoc (core/main-menu-state cfg) :global-config {})]
    (is (not (some #{:news} (core/main-menu-choices enabled))))
    (is (not (str/includes? (core/strip-ansi (core/view enabled)) "Newsfeed")))
    (with-redefs [core/dev-newsfeed? true]
      (is (not (some #{:news} (core/main-menu-choices disabled))))
      (is (some #{:news} (core/main-menu-choices enabled))))
    (let [picker (assoc disabled :step :news-channels)]
      (is (= picker (first (core/update-fn picker (msg/key-press "enter"))))))))

(deftest channel-navigation-empty-reader-and-background-results
  (with-redefs [core/flash-on-enter? false
                core/dev-newsfeed? true]
    (let [cfg {:tui {:news {:channels ["announcements" "events"]}}}
          base (core/main-menu-state cfg)
          idx (.indexOf (core/main-menu-choices base) :news)
          [picker _] (core/update-fn (assoc base :menu-idx idx) (msg/key-press "enter"))
          [focused _] (core/update-fn picker (msg/key-press :down))
          [reader _] (core/update-fn focused (msg/key-press "enter"))
          snapshot (assoc (:news base) :ready #{"announcements" "events"} :loading? false)
          [loaded _] (core/update-fn (assoc reader :news-service {:id :test})
                                     {:type :news-updated :service-id :test :news snapshot})
          [back _] (core/update-fn loaded (msg/key-press :escape))
          [main _] (core/update-fn back (msg/key-press :escape))]
      (is (= :news-channels (:step picker)))
      (is (str/includes? (core/strip-ansi (core/view picker)) "#events (0)"))
      (is (= "events" (:news-channel reader)))
      (is (str/includes? (core/strip-ansi (core/view loaded)) "No posts in the last 7 days."))
      (is (= 1 (:news-index back)))
      (is (= idx (:menu-idx main)))
      (is (= snapshot (:news main)))
      (is (= reader (first (core/update-fn reader {:type :news-updated :service-id :stale :news snapshot}))))
      (is (= 130 (:exit-code (first (core/update-fn loaded (msg/key-press "c" :ctrl true))))))))
  (is (not (some #{:news} (core/main-menu-choices (core/main-menu-state {}))))))

(deftest reader-preserves-position-and-supports-paging
  (let [old (post "old" "2026-11-15T01:00:00Z")
        fresh (post "fresh" "2026-11-15T02:00:00Z")
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :term-height 18 :news (loaded-state [old]) :news-offset 3)
        next-state (ui/preserve-position state
                                         (assoc state :news (news/apply-page (:news state) "announcements"
                                                                             day [old fresh] now)))
        [end _] (ui/update-screen next-state (msg/key-press :end))
        [home _] (ui/update-screen end (msg/key-press :home))]
    (is (= (:key (get (ui/reader-lines state) 3))
           (:key (get (ui/reader-lines next-state) (:news-offset next-state)))))
    (is (nil? (:news-offset end)))
    (is (pos? (:offset (ui/page end))))
    (is (zero? (:news-offset home)))
    (is (some #(str/includes? (:text %) "\u001b[4m") (ui/reader-lines next-state)))
    (is (= 5 (:news-offset (first (ui/update-screen home (msg/key-press :page-down))))))))

(deftest scrolling-reuses-channel-layout
  (let [state (assoc (core/main-menu-state {}) :step :news-channels :term-height 18
                     :news (loaded-state [(post "one" "2026-11-15T01:00:00Z")]))
        entered (first (core/update-fn state (msg/key-press :enter)))
        calls (atom 0)
        layout ui/reader-lines]
    (with-redefs [ui/reader-lines (fn [s] (swap! calls inc) (layout s))]
      (let [scrolled (first (core/update-fn entered (msg/key-press :up)))]
        (is (some? (:news-offset scrolled)))
        (is (str/includes? (ui/render scrolled nil "") "Post one"))
        (is (zero? @calls))
        (let [resized (first (core/update-fn scrolled (msg/window-size 75 18)))]
          (ui/render resized nil "")
          (is (= 1 @calls)))))))

(deftest reader-scrollbar-tracks-position-and-content-size
  (let [article (post "one" "2026-11-15T01:00:00Z")
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :term-width 90 :term-height 19 :news (loaded-state [article]))
        top (ui/page (assoc state :news-offset 0))
        bottom (ui/page state)
        dim-thumb (style/dim "░")
        thumb-rows (fn [page]
                     (keep-indexed (fn [i line]
                                     (when (str/includes? line dim-thumb) i))
                                   (str/split-lines (:rendered page))))
        top-rows (thumb-rows top)
        bottom-rows (thumb-rows bottom)
        longer (ui/page (assoc state :news (loaded-state [(update article :text str "\n" (:text article))])))
        fits (ui/page (assoc state :term-height 50))
        narrow (ui/page (assoc state :term-width 30 :news-offset 0))]
    (is (= [2 3 4] top-rows))
    (is (= [5 6 7] bottom-rows))
    (is (< (count (thumb-rows longer)) (count bottom-rows)))
    (is (empty? (thumb-rows fits)))
    (is (some #(str/starts-with? % " │    Alex") (str/split-lines (core/strip-ansi (:rendered top)))))
    (is (some #(str/starts-with? % " │ Alex") (str/split-lines (core/strip-ansi (:rendered narrow)))))
    (is (every? #(= 29 (ansi-width/string-width %)) (str/split-lines (:rendered narrow))))))


(deftest news-reader-layout-and-bottom-following
  (let [old (assoc (post "old" "2026-11-15T01:00:00Z")
                   :text (apply str (repeat 150 "x")) :reactions "🎉 3")
        fresh (post "fresh" "2026-11-15T02:00:00Z")
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :term-height 20 :term-width 100 :news (loaded-state [old fresh]))
        rows (ui/reader-lines state)
        texts (mapv :text rows)
        plain (mapv core/strip-ansi texts)
        page (ui/page state)
        [scrolled _] (ui/update-screen state (msg/key-press :up))
        [back-to-bottom _] (ui/update-screen scrolled (msg/key-press :end))
        updated (ui/preserve-position back-to-bottom
                  (assoc back-to-bottom :news (loaded-state [old fresh
                         (post "latest" "2026-11-15T03:00:00Z")])))]
    (is (= "Alex" (first plain)))
    (is (str/includes? (first texts) "\u001b[1m"))
    (is (every? #(<= (count %) 70) (filter #(re-matches #"x+" %) plain)))
    (is (some #{"🎉 3"} plain))
    (is (some #(re-matches #"─+" %) plain))
    (is (< (.indexOf plain "🎉 3") (.lastIndexOf plain "Alex")))
    (is (= (:offset page) (:max-offset page)))
    (is (str/includes? (core/strip-ansi (:rendered page)) "↑"))
    (is (< (:news-offset scrolled) (:offset page)))
    (is (nil? (:news-offset updated)))
    (is (= (:offset (ui/page updated)) (:max-offset (ui/page updated))))
    (is (str/includes? (:rendered (ui/page updated)) "Post latest"))
    (let [narrow (assoc state :term-width 30)
          lines (str/split-lines (core/strip-ansi (:rendered (ui/page narrow))))]
      (is (every? #(<= (ansi-width/string-width %) 30) lines)))))


(deftest persistent-cache-throttles-restarts-and-failures
  (let [root (fs/create-temp-dir {:prefix "jus-news-cache-"})
        path (fs/path root "news.edn")
        current (atom now)
        calls (atom [])
        options {:cache-path path :now #(deref current) :request-gap-ms 0
                 :fetch (fn [channel date _]
                          (swap! calls conj [channel date])
                          (if (= date day) [(post "saved" "2026-11-15T01:00:00Z")] []))}]
    (try
      (let [service (runtime/start! ["announcements"] nil options)]
        (try (is (= #{"announcements"} (:ready (await-idle service))))
             (finally (runtime/stop! service))))
      (is (= 7 (count @calls)))
      (let [service (runtime/start! ["announcements"] nil options)]
        (try
          (is (= ["saved"] (mapv :id (get-in service [:initial-state :messages "announcements"]))))
          (is (false? (:loading? (await-idle service))))
          (is (= 7 (count @calls)))
          (finally (runtime/stop! service))))
      (swap! current #(.plusSeconds ^Instant % 1800))
      (let [service (runtime/start! ["announcements"] nil options)]
        (try (await-idle service) (finally (runtime/stop! service))))
      (is (= 9 (count @calls)))
      (swap! current #(.plusSeconds ^Instant % 1800))
      (let [failed (runtime/start! ["announcements"] nil
                      (assoc options :fetch (fn [& _] (swap! calls conj :failure)
                                              (throw (ex-info "offline" {})))))]
        (try (is (seq (:errors (await-idle failed)))) (finally (runtime/stop! failed))))
      (let [count-after-failure (count @calls)
            restarted (runtime/start! ["announcements"] nil options)]
        (try
          (is (= ["saved"] (mapv :id (get-in restarted [:initial-state :messages "announcements"]))))
          (await-idle restarted)
          (is (= count-after-failure (count @calls)))
          (finally (runtime/stop! restarted))))
      (finally (fs/delete-tree root)))))

(deftest cache-reservation-is-shared-across-independent-readers
  (let [root (fs/create-temp-dir {:prefix "jus-news-reservation-"})
        path (fs/path root "news.edn")]
    (try
      (is (zero? (:wait-ms (cache/reserve! path ["events"] now news/refresh-ms))))
      (is (= 1800000 (:wait-ms (cache/reserve! path ["events"] now news/refresh-ms))))
      (is (= 1 (:wait-ms (cache/reserve! path ["events"] (.plusMillis now 1799999) news/refresh-ms))))
      (is (zero? (:wait-ms (cache/reserve! path ["events"] (.plusMillis now 1800000) news/refresh-ms))))
      (finally (fs/delete-tree root)))))


(deftest slack-links-and-dimmed-emoji
  (let [archive-url "https://clojurians-log.clojureverse.org/announcements/2026-11-17/1794928347.854849"
        desktop "slack://channel?team=T03RZGPFR&id=C06MAR553&message=1794928347.854849"
        web "https://clojurians.slack.com/archives/C06MAR553/p1794928347854849"
        arrow (if @style/windows-10? ">" "↗")
        article (assoc (post "one" "2026-11-15T01:00:00Z") :url archive-url
                       :text "Try 🎉 now" :reactions "🎉 3")
        state (assoc (core/main-menu-state {}) :step :news-reader :news-channel "announcements"
                     :news (loaded-state [article]))
        rendered (str/join "\n" (map :text (ui/reader-lines state)))]
    (is (= {:desktop desktop :web web} (archive/slack-links "announcements" archive-url)))
    (is (= {:desktop "slack://channel?team=T03RZGPFR&id=C068E9L5M2Q&message=1794928347.854849"
            :web "https://clojurians.slack.com/archives/C068E9L5M2Q/p1794928347854849"}
           (archive/slack-links "ai-assisted-coding"
                                "https://clojurians-log.clojureverse.org/ai-assisted-coding/2026-11-17/1794928347.854849")))
    (is (nil? (archive/slack-links "unknown" archive-url)))
    (is (nil? (archive/slack-links "announcements" "https://example.org/bad")))
    (is (str/includes? rendered (style/hyperlink (str "View in Slack" arrow) desktop)))
    (is (str/includes? rendered (style/hyperlink (str "Web" arrow) web)))
    (is (str/includes? rendered "\u001b[2m🎉"))
    (is (str/includes? (str/join "\n" (map :text (ui/reader-lines
         (assoc state :news-channel "unknown" :news {:messages {"unknown" [article]}}))))
                       "Slack link unavailable"))))

(deftest static-snapshot-never-fetches-writes-or-expires
  (let [root (fs/create-temp-dir {:prefix "jus-news-static-"})
        path (fs/path root "news.edn")
        calls (atom 0)
        old (post "saved" "2026-11-15T01:00:00Z")]
    (try
      (let [live (runtime/start! ["announcements"] nil
                   {:cache-path path :now (constantly now) :request-gap-ms 0
                    :fetch (fn [_ date _] (if (= date day) [old] []))})]
        (try (await-idle live) (finally (runtime/stop! live))))
      (let [saved (slurp (str path))
            static (runtime/start! ["announcements"] nil
                     {:cache-path path :now (constantly (.plusSeconds now (* 40 86400)))
                      :fetch-enabled? false :fetch (fn [& _] (swap! calls inc) [])})]
        (try
          (.join ^Thread (:worker static) 2000)
          (is (= ["saved"] (mapv :id (get-in static [:initial-state :messages "announcements"]))))
          (is (true? (get-in static [:initial-state :static?])))
          (is (= 0 @calls))
          (is (= saved (slurp (str path))))
          (finally (runtime/stop! static))))
      (finally (fs/delete-tree root)))))
