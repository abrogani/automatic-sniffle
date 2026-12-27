# CloudStream

Flixclusive provider that runs CloudStream (`.cs3`) plugins unmodified, on a bundled CloudStream runtime
(`cloudstream.jar`, added by the root build through `cs3Providers`). Ships with no repositories or plugins.

> [!WARNING]
> **Expect this provider to break from time to time.** It is tightly coupled to CloudStream's internals, to the libraries
> and `PreviewActivity` that Flixclusive ships, and to hidden Android APIs. An update to any of them, or to a plugin, can
> break it until it's fixed.

## Source layout

| Package | Responsibility |
|---|---|
| `CloudStream.kt` | Plugin entry, wiring, automatic updates (at most every 12 h). |
| `runtime/` | One-time CloudStream setup; loads and unloads plugins, one `DexClassLoader` each. |
| `repo/` | Repository links, plugin lists, verified install, update, rollback. |
| `activity/` | Borrowed activity for plugin settings and site checks. |
| `feature/` | Catalog, search, metadata, links, cross-match. |
| `settings/` | Manager screen, in CloudStream's colors, icons and font (`assets/fonts`). |
| `util/` | IDs and model mapping. |

## Plugin settings

Plugins open their settings and Cloudflare or login popups on an `AppCompatActivity`, which the host doesn't have.
`ActivityBorrower` starts the host's declared `PreviewActivity` and swaps `ActivityThread.mInstrumentation` so that
single launch creates `PluginActivity` instead. The original is restored when the activity is created, or after 5 s.
This uses hidden Android APIs; if it fails, a message is shown and nothing else is affected.

Popups can only appear on that page, not while browsing. The plugin is reloaded when the page closes.

## Behaviour worth knowing

- **Resources:** `requiresResources` is on for the font, so the host replaces `LocalResources` with ours and Material
  sheets crash on their own strings. `CloudStreamTheme` puts the host's resources back.
- **IDs:** a media `id` encodes plugin, API and URL. `Episode.id` holds the CloudStream `data`, sub and dub together.
- **Mislabelled series:** some plugins list series as movies, which the host can't open. Three items are checked the
  first time; if one is a series, all of that plugin's "movies" open as series. Saved per plugin version.
- **Cross-match:** `getByFuzzy` never searches. It returns the title with every season filled in, because the host drops
  the episode otherwise. `getLinks` does the searching: six plugins at a time, 60 s at most, 15 s after the first stream.
- **Fallback:** if a title's own plugin gives no stream, or was turned off or removed, every other enabled plugin is asked
  the same way. Tags, years and "Season 2" are taken out of the title first.
- **Matching:** same normalized title and a year within 1. Longer or shorter titles need a matching year or IMDb/TMDB id.
- **Removing a repository** removes its plugins too. If it, or one of its plugins, disappears upstream, installed plugins
  keep working without updates and the manager says so.
- **Install, update and remove** run one at a time and finish even if the screen is closed. Each re-reads the saved list
  first, so nothing removed or turned off comes back. Files with no saved plugin are deleted at start.
- **Saved titles** whose plugin is missing open with the same plugin from another repository, if one is installed.
- **Updates:** a new version that fails to load is rolled back and skipped until the next one.
- **Not supported:** DRM streams (skipped), `http://` streams (sent, but the host blocks cleartext), posters that need
  headers, plugin video actions, sync.

## Tests

`./gradlew :CloudStream:testDebugUnitTest` for parsing, matching, mapping and time limits. Device tests:

```
./gradlew :CloudStream:assembleDebugAndroidTest
adb shell am instrument -w -e class com.abrogani.cloudstream.CloudStreamFlowTest com.abrogani.cloudstream.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e names all -e class com.abrogani.cloudstream.CloudStreamCompatTest com.abrogani.cloudstream.test/androidx.test.runner.AndroidJUnitRunner
```

`CloudStreamCompatTest` runs every plugin of a public repository and writes `files/compat.jsonl`. Building the device tests
leaves their dex in `build/intermediates/dex`, which `make` then packs into the `.flx`; run `clean` before `make`.
