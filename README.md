# PPV.st TV

Android TV app and Roku channel for PPV events and 24/7 streams, with sports
categories, event status, and source selection.

- **Android TV:** standalone app with native video and embedded web playback.
- **Roku TV:** embedded streams use a Docker playback bridge on your PC or home
  server. **Roku playback has not yet been verified end to end.**

Run the commands below from the repository root.

## Release both apps together

After pushing these changes to your GitHub repository's default branch, open
**Actions → Release Roku and Android → Run workflow**. There is no version
input and no tag to create. Each run automatically chooses a new version,
builds and tests both apps, creates the GitHub tag, and publishes:

- `ppvst-roku-*.zip`: install through the Roku developer installer.
- `ppvst-tv-*.apk`: signed Android TV APK, using the existing build's certificate.
- `SHA256SUMS.txt`: checksums for both downloads.

For the next update, push your code changes and run the same workflow again.
**You do not need to edit a version number.** Version generation accounts for
existing tags, published releases, failed drafts, and workflow run numbers.
Both apps receive the same generated version; Android's update button compares
that version with the installed app.

Both build jobs must pass before publication. Files are uploaded into a draft
before publication, and existing published assets are preserved. GitHub's
built-in token handles the release; no additional release token is required.

## Shared settings: edit once for both apps

[`shared/app.properties`](shared/app.properties) controls the displayed app
name, brand, API base URL and stream path, top navigation labels,
primary actions, and theme colors. Android reads it through Gradle; the Roku
packager resolves the same values into native BrightScript, XML, the manifest,
and generated UI textures. The fonts and artwork in `app/src/main/res/` are
also included in the Roku build.

Both apps must be rebuilt after a common setting changes. Their native screens
and playback implementations remain platform-specific. Roku's bridge address
is a per-device setting, configured in its Settings screen.

`app.version` is a prefilled fallback for local builds. Release workflows
supply `PPV_BUILD_VERSION` automatically, so leave the fallback alone for
normal releases. Generated versions use three numeric components, each from
0 to 999. Android's version code is `MAJOR * 1000000 + MINOR * 1000 + PATCH`,
which keeps updates increasing even when a component rolls over.

Validate shared settings and Roku packaging with:

```sh
python3 tools/project_config.py
python3 -m unittest discover -s tests -v
```

## Android TV

### Updates inside the app

After installing version 1.2.0 or newer, **Update** appears in the top bar only
when a newer stable GitHub release contains this app's APK. Select it with the
remote to download the APK, see progress, and open Android's install prompt.
Android may first ask you to allow installs from this app; enable that once
and return to continue installation. You still confirm the system's Install
button. If you cancel, **Install update** lets you reopen the prompt without
downloading again.

The app checks on launch/return, with a six-hour interval between successful
checks. Downloads use Android's download service and can be resumed when you
reopen the app. The APK is checked for the correct package, newer version,
matching signing certificate, device compatibility, and GitHub checksum when
available. The installer receives only a verified copy in private app storage.

GitHub Actions automatically embeds `GITHUB_REPOSITORY`, so updates point to
the same **public repository** that built the APK. For local builds, optionally
set `updates.repository=OWNER/REPOSITORY` in `shared/app.properties`. A blank
value outside GitHub Actions disables update checks. Private releases requiring
authentication are not supported; no GitHub tokens are embedded in the app.
Keep the APK signing key consistent between releases.

### Install

In GitHub, open **Releases**, select the newest release, and download its
`ppvst-tv-*.apk`. Sideload it once to get the in-app updater. Future versions
can be installed with the app's **Update** button.

Debug APKs remain available under **Actions → Build Android TV APK** for
local development.

### Build locally

Requires JDK 21, Gradle 9.3.1, and the project's Android SDK installed/configured.

```sh
gradle :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Unit tests: `gradle :app:testDebugUnitTest`

## Roku TV

Requires **Python 3.9+** to package the channel (the PowerShell 7 wrapper also
uses Python), **Docker Engine
with Compose** (or Docker Desktop with Linux containers) for playback, and a
Roku on the same home network as the Docker host. **The host must stay on and
awake while you watch.** No public internet exposure or router port forwarding
is needed.

### 1. Start the playback bridge

On Debian 13, install Docker and start the bridge from your terminal:

```sh
bash ./roku/bridge/install-debian.sh
```

If Docker and Compose are already installed:

```sh
docker compose -f ./roku/bridge/compose.yml up -d --build
```

On Linux, prefix Docker commands with `sudo` if your user lacks Docker access.
The Debian installer disables automatic startup. After a reboot, run
`sudo systemctl start docker` and then the Compose command above to watch.
The playback container's automatic restart policy is also disabled.

The first run downloads and builds the external
[PPV resolver](https://github.com/Lunatic16/ppv-hls-proxy). It resolves embedded
sources and relays video through port **3003**.

### 2. Build and install the Roku app

```sh
python3 ./roku/build.py
```

Or with PowerShell 7:

```powershell
pwsh -File ./roku/build.ps1
```

ZIP: `build/roku/ppvst-roku.zip`

Alternatively, download **ppvst-roku-channel** from a successful
**Actions → Build Roku TV Channel** run and extract the download to get this ZIP.

[Enable Roku developer mode](https://developer.roku.com/dev/docs/developer-setup),
open the Roku's displayed address in your computer's browser, log in as
**rokudev** with the password you created, and upload the ZIP.

### 3. Point Roku at the bridge

Find the Docker host's LAN IP address (`ipconfig` on Windows). In the Roku app,
press **\* → Playback bridge address** and enter, for example:

```text
http://192.168.1.50:3003
```

Save, select an event, and choose a source. Use your host's actual IP address;
`localhost` on Roku refers to the TV itself.

## Configuration

| Setting | Where to change it | Rebuild required? |
| --- | --- | --- |
| Roku playback bridge address | Roku app: **\* → Playback bridge address** | No; saved on the Roku |
| Roku default bridge address | `bridgeUrl` in [roku/config.json](roku/config.json) | Yes; a saved address takes precedence |
| Both apps' catalog API | `api.baseUrl` and `api.streamsPath` in [shared/app.properties](shared/app.properties) | Yes, both apps |
| Both apps' branding, version, navigation, and colors | [shared/app.properties](shared/app.properties) | Yes, both apps |

Event listings and individual stream URLs are fetched at runtime.

For bridge errors, check its logs:

```sh
docker compose -f ./roku/bridge/compose.yml logs --tail 50
```

See [Roku setup and troubleshooting](roku/README.md) and
[API investigation and verification status](API_VERIFICATION.md).
