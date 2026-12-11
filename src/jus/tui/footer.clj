(ns jus.tui.footer)

(defn render
  "Render controls with the shared left margin and two blank rows by default.
   Call directly after the screen's final content or status row."
  ([controls] (render controls 2))
  ([controls blank-rows]
   (str (apply str (repeat (inc blank-rows) "\n")) "  " controls)))
