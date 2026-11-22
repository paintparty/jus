<!-- <h1><span>&#x262F;&#xFE0E;</span> <i>jus</i></h1> -->

<!-- ### &#x262F;&#xFE0E;
<h1><img height="50px" valign="center" align="left" src="resources/graphics/jus-logo-1.svg"> jus</h1> -->

<!-- # ◒ &nbsp;jus -->

<h1>
  <img src="resources/graphics/jus-combomark-bold-black.svg#gh-light-mode-only" width="75"></img>
  <img src="resources/graphics/jus-combomark-bold-white.svg#gh-dark-mode-only" width="75"></img>
</h1>


**A TUI app for Clojure dialects.**

<br>

Scaffold new projects, launch REPLs, and explore community resources.

<br>

Built on [Babashka](https://babashka.org/) + [Charm](https://github.com/TimoKramer/charm.clj), with help from [cljfmt](https://github.com/weavejester/cljfmt).

Project Wizard dispatches to [deps-new](https://github.com/seancorfield/deps-new).
Library projects receive jus's README template, filled with the project details,
dependency coordinate, source namespace, date, and selected license.
They also include a git dependency guide and `bb git-deps-docs` to refresh it
after tagging a release (`bb git-deps-docs v0.1.0` selects a specific tag).

<br>

<p align="center">
  <img src="resources/screens/motion/main-menu_light-mode.gif#gh-light-mode-only"></img>
  <img src="resources/screens/motion/main-menu_dark-mode.gif#gh-dark-mode-only"></img>
</p>

<br>

## Features

• &nbsp;  **Launch the ***New Project Wizard*** to scaffold a new Clojure [deps.edn](https://clojure.org/reference/deps_edn) project. More project types coming soon.**

<p align="center">
  <img src="resources/screens/motion/project-wizard_light-mode.gif#gh-light-mode-only"></img>
  <img src="resources/screens/motion/project-wizard_dark-mode.gif#gh-dark-mode-only"></img>
</p>

<br>

• &nbsp;  **Launch an interactive REPL for a given dialect:**

<p align="center">
  <img src="resources/screens/motion/launch-repl_light-mode.gif#gh-light-mode-only"></img>
  <img src="resources/screens/motion/launch-repl_dark-mode.gif#gh-dark-mode-only"></img>
</p>

<br>

• &nbsp;  **Explore Clojure community resources:**

<p align="center">
  <img src="resources/screens/motion/community-resources_light-mode.gif#gh-light-mode-only"></img>
  <img src="resources/screens/motion/community-resources_dark-mode.gif#gh-dark-mode-only"></img>
</p>


<br>

## Status
Early days.

<br>

## Requirements
[Java](https://clojure.org/guides/install_clojure#java) <br>
[Clojure](https://clojure.org/guides/install_clojure) <br>
[Babashka`v1.13.222`](https://github.com/babashka/babashka#installation) <br>
[bbin](https://github.com/babashka/bbin)
<br>

## Installation

You can install jus via `in-1` or `bbin`

### Install with `bbin`
If not already installed,
 [follow these instructions](https://github.com/babashka/bbin#installation) to install `bbin`.

Then install jus:

```
bbin install io.github.paintparty/jus
```

#### Uninstall with `bbin`
```
bbin uninstall jus
```
<br>

### Install with `in-1`

[in-1](https://in-1.cc) is a very simple way to install lots of things quickly and with no prerequisites.

> Note: `in-1` works for Bash, Zsh and Fish. See [the install page](https://in-1.cc/install/) specifics.

To try `jus` without installing it permanently, just run:

```
source <(curl -sL in-1.cc) jus    # Bash or Zsh
curl -sL in-1.cc | source - jus   # Fish shell
```

The `jus` command will be installed in `/tmp/in-1/bin/jus` and then `/tmp/in-1/bin` will be added to your `PATH`. That means `jus` is only available in the shell you installed it into.

To install `jus` (more permanently) in `$HOME/.local/bin/jus`, run:

```
source <(curl -sL in-1.cc) --local in-1   # First install ~/.local/bin/in-1
in-1 jus                                  # Then install jus (or anything else) in ~/.local/bin/jus
```

> Note: `--local` is just shorthand for `PREFIX=$HOME/.local`, which you can use to install to some other place. Just be sure that `$PREFIX/bin` is in your `PATH`.

#### Uninstall with `in-1`

To uninstall `jus`, just run `in-1 --uninstall jus`.

<br>


## Usage
Launch the TUI:
```
jus
```
<br>

For running tasks in projects that contain a `bb.edn`, check out [bbtl](https://github.com/paintparty/bbtl).

<br>

## Command Central

Choose **Command Central** to browse existing projects and read their READMEs.
Use **Add an existing project**, then **Choose from my favorites...** to start browsing
from a configured `:parent-dirs` directory, or **Browse file tree...** to start
at home. Confirm the project directory and config destination before saving.
You can also edit
`~/.config/jus/config.edn` (or `$XDG_CONFIG_HOME/jus/config.edn`) directly:

```clojure
{:tui {:projects {:paths ["~/Developer/my-app"
                         "/absolute/path/to/another-project"]}}}
```

Keep any existing `:groups`, `:developers`, and `:parent-dirs` in that same map.
Only explicitly listed projects appear. Jus does not discover projects by
scanning your home directory or the new-project wizard's favorite directories.

The five most recently modified projects from the last 14 days appear first;
the remaining projects sort alphabetically. Activity uses file modification
times, including nested source files, rather than when you open a project in
Jus. Common generated directories (`.git`, `target`, `node_modules`, caches,
and build outputs) and symbolic links are skipped. Each scan is bounded to
20,000 entries, 24 levels, and one second per project; incomplete scans are
identified in the dashboard. Opening Command Central automatically reloads
config and refreshes activity. Press **R** to refresh the projects list while
the dashboard is open. **Browse fiddles** is selected initially when fiddles are saved; otherwise
**Add an existing project** is selected.

**Read the README** opens an existing top-level README, preferring Markdown.
Markdown is rendered with [Glow](https://github.com/charmbracelet/glow) when it
is installed on your `PATH` (`brew install glow` on macOS). Images appear as
dim, padded boxes labeled with their filenames. Without Glow, the viewer falls back to text.
Use arrows to scroll, Space/PgDn/PgUp to page, Home/End to jump, and Escape to
return. The README wizard, test wizard, review wizard, and reorientation tasks
are outside this first version.

**Open README in browser** starts a live preview with [Grip](https://github.com/joeyespo/grip)
and opens it in your default browser. Install `grip` on your `PATH` to use this task
(`brew install grip` on macOS or `pip install grip`). Jus starts at port `6419` and
tries the next port if it is in use. The preview runs until you quit Jus, and Grip
uses GitHub's Markdown API to render the README.

**Create a CHANGELOG** appears when the project has no `CHANGELOG.md`. It creates
the starter changelog without replacing an existing file and reports the result
below the task menu. The description comes from `deps.edn` metadata or the README.

**Open in a new terminal tab** starts a shell in the selected project directory
in Ghostty 1.3 or newer on macOS. Jus stays open in the original tab.

## Fiddles

Choose **Fiddle** in the New Project Wizard, enter a name, and confirm the full
path. Jus creates just `deps.edn` (`{:paths ["."]}`) and `scratch.clj`, with a
`scratch` namespace and a comment-form example. Open that file in your editor
to experiment. No extra dependencies or REPL startup are required by the wizard.

Fiddles default to `~/jus/fiddles/<name>`. Override the parent directory in your
existing config:

```clojure
{:tui {:projects {:fiddle-dir "~/experiments"}}}
```

Jus automatically saves created fiddle paths under `:fiddle-paths` in that same
map, preserving other settings. **Browse fiddles** appears first in Command
Central when paths are saved, and is selected by default. Fiddles appear in
this separate list, sorted by file modification time. Select one to see its
full path and scroll through a read-only view of `scratch.clj`. Escape returns
to the list; **R** refreshes config and activity. Missing directories remain
visible as unavailable. Edit `:fiddle-paths` to remove saved entries.

Existing destinations are never overwritten. If registration fails after
creation, the wizard preserves the files and offers **Retry saving fiddle**;
retrying saves only the path. Fiddles are persistent and are never cleaned up
automatically.

## Newsfeed

Add public Clojurians archive channels to `~/.config/jus/config.edn`
(or `$XDG_CONFIG_HOME/jus/config.edn`), alongside the existing `:projects` map:

```clojure
{:tui {:projects {;; Keep your existing project settings here.
                 }
       :news {:channels ["announcements" "releases" "events"]}}}
```

The main menu hides **Newsfeed** by default. Set `dev-newsfeed?` in `jus.tui.core`
to `true` in a development checkout to show it when channels are configured.
Restart Jus after changing subscriptions. Choose a channel to read its top-level
posts from the last seven UTC calendar days, oldest first, with the latest posts
at the bottom. Counts show recent posts. Empty channels remain visible with `(0)`.

Newsfeed is currently in a development-only static mode: it displays the existing
local cache without contacting the archive or changing the cache. The source
switch `fetch-enabled?` in `jus.tui.news.runtime` controls live fetching. Cached
posts remain visible even after their original seven-day window passes.

When live fetching is enabled, Jus caches the last seven UTC days and reserves
refresh batches at most once every 30 minutes while open. It fetches missing days
and checks today and yesterday for delayed updates, with sequential requests and
backoff on errors. There is no Slack login or persistent read tracking.

Links use the text supplied by the archive. When the archive only supplies a
URL, Jus uses a short label based on the destination. Older cache entries may
show extra text where the original link boundaries were lost.

**View in Slack** opens the original message in the Slack desktop app.
**Web** gives you the regular Slack permalink for the same message. The
source mapping `slack-channel-ids` in `jus.tui.news.archive` currently includes
`announcements` and `ai-assisted-coding`; other channels show “Slack link unavailable” until their IDs
are added. Slack access requires membership in the workspace. Use arrows to scroll,
Space/PgDn/PgUp to page, Home/End to jump, and Escape to return to channels.

## Roadmap 
Based on usage patterns and subject to community feedback going forward, here is a short list of features being considered:

- Support idiomatic new project templates for additional dialects. Currently, the new project wizard produces a deps.edn project structure and bb.edn for JVM clojure projects. In order of priority, support is planned for:

  1. Babashka
  2. CLJS Browser
  3. CLJS Node
  4. Squint
  5. nbb
  6. Jolt

- Leverage the TUI to expose the functionality of existing deps.edn project utility libs such as [neil](https://github.com/babashka/neil), similar to how jus currently dispatches to [deps-new](https://github.com/seancorfield/deps-new)

- A search UI for discovery of libs/functions à la [The Clojure Toolbox](https://www.clojure-toolbox.com/), [clojure.land](https://clojure.land/), or [Cloogle](https://cloogle.phronemophobic.com/doc-search.html)

- Creation of a floating modal-panel to leverage for contextual menus and alerts (info, errors, warnings, and query results).

- Automated "recent news" aggregator feed for people who want to limit their exposure to the UI of Slack, Reddit, etc.

- Interactive discovery, via pregenerated menu (at TUI app lauch), of relevant info for Clojure development:
  - Java/JDK version and install locations
  - Clojure version and install location
  - Clojure CLI tools installation status
  - Similar info about other dialects such as Babashka
  - If something that corresponds to one of these slots is not installed, the app could feature a CTA UI that would prompt the user to confirm installation process, which would exit the TUI and initiate the install.


<br>

## Development

### Install locally with bbin

Use this when developing from a checkout. The installed command continues to
use this local source tree, so Clojure source edits are available the next time
you run it.

1. Install [bbin](https://github.com/babashka/bbin) and make sure its bin
   directory is on your `PATH`:

   ```sh
   brew install babashka/brew/bbin
   echo 'export PATH="$PATH:$HOME/.local/bin"' >> ~/.zshrc
   exec zsh
   ```

2. Clone this repository and enter it:

   ```sh
   git clone git@github.com:paintparty/jus.git jus
   cd jus
   ```

3. Install this checkout under a development-safe command name:

   ```sh
   bbin install . --as jus-local
   ```

   bbin reads this project's `:bbin/bin` configuration, which launches
   `jus.tui.core` with `-m`. The `--as` name avoids replacing a separately
   installed `jus` command.

4. Run it:

   ```sh
   jus-local
   ```

5. Remove the local command when finished:

   ```sh
   bbin uninstall jus-local
   ```

To install the checkout as the normal command instead, use
`bbin install . --as jus` and run `jus`.

<br>

## Contributing
Issues for bugs, improvements, or features are very welcome.

Please file an issue for discussion before starting or submitting a PR.

If you want to submit a PR against an open issue, start by dropping a message in the open issue before doing any work or issuing a PR, in order to initiate communication and make sure everyone is on the same page.

If you have a feed that you want featured in the Community Resources section,
please add it to one or more of the aggregators or curated lists that are
featured in various resource menus, for example:
   
- [Planet Clojure](http://planet.clojure.in)
- [Excellent Clojure](https://gist.github.com/ssrihari/0bf159afb781eef7cc552a1a0b17786f)
- [Awesome Clojure](https://github.com/razum2um/awesome-clojure)


<br>

## License

Copyright © 2026 Jeremiah Coyle

This program and the accompanying materials are made available under the
terms of the Eclipse Public License 2.0 which is available at
http://www.eclipse.org/legal/epl-2.0.

This Source Code may also be made available under the following Secondary
Licenses when the conditions for such availability set forth in the Eclipse
Public License, v. 2.0 are satisfied: GNU General Public License as published by
the Free Software Foundation, either version 2 of the License, or (at your
option) any later version, with the GNU Classpath Exception which is available
at https://www.gnu.org/software/classpath/license.html.

