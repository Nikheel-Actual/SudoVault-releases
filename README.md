<p align="center">
  <img src="docs/images/logo.svg" alt="SudoVault" width="96" height="96">
</p>

<h1 align="center">SudoVault</h1>

<p align="center">
  Keep every part of your life in its own compartment.<br>
  SudoVault organises your <b>Bitwarden</b> or self-hosted <b>Vaultwarden</b> vault into personas, gives every site its own email alias, and splits your accounts across three Bitwarden accounts by risk.
</p>

<p align="center">
  <a href="https://nikheel-actual.github.io/SudoVault/">Website</a> ·
  <a href="https://github.com/Nikheel-Actual/SudoVault-releases/releases/latest/download/SudoVault.msi">Download for Windows</a> ·
  <a href="https://github.com/Nikheel-Actual/SudoVault-releases/releases">All releases</a> ·
  <a href="https://github.com/Nikheel-Actual/SudoVault-releases/issues">Report an issue</a>
</p>

<p align="center">
  <img src="docs/images/home.png" alt="SudoVault's Personas home: John Smith, Nova Reyes and Alex Hart, each with their own browser, email relay and vault folder." width="900">
</p>

Free software under **GPL-3.0**, built with Kotlin Multiplatform and Compose Multiplatform. SudoVault is an independent project and is not affiliated with or endorsed by Bitwarden, Inc. Screens show made-up example data.

## Three Bitwarden accounts, sorted by risk

Each risk profile is its own Bitwarden account, with its own email, master password and personas. If one is ever breached, the other two aren't touched.

<img src="docs/images/risk-profiles.png" alt="The three risk profiles: Verified (banking, school, government), Verified Alias (gaming, shopping, subscriptions) and Pseudonym (forums, social media, communities)." width="100%">

## Personas, all the way down

Inside each risk profile, everything is organised by who you are on that site, so a link or a breach in one part stays inside it.

<img src="docs/images/how-it-works.png" alt="Persona (e.g. John Smith), then Profile (Gaming, Social Media), then Account (Xbox Live, Instagram), then Items (Login, Recovery codes)." width="100%">

## A closer look

| Everything for a site, in one place | Same person, different alias |
|---|---|
| <img src="docs/images/gaming.png" alt="The Gaming profile with the Xbox Live login open: its own alias, password, two-step login and live 2FA code."> | <img src="docs/images/social.png" alt="The Social Media profile with the Instagram login open: a different alias from Xbox Live."> |
| **See what links your lives together** | **Each profile unlocks on its own** |
| <img src="docs/images/audit.png" alt="The Audit tab with findings for a shared password, a missing alias, a short password and an insecure site."> | <img src="docs/images/unlock.png" alt="The unlock screen for the Pseudonym profile, a separate Bitwarden account with its own master password."> |

## Install on Windows

1. Download the installer, **SudoVault.msi**, from the [latest release](https://github.com/Nikheel-Actual/SudoVault-releases/releases/latest).
2. Double-click it. It installs for you only, so there's no administrator prompt.
3. If Windows shows **"Windows protected your PC"**, click **More info → Run anyway** (the installer isn't signed with a paid Microsoft certificate).

That's all: no Java, Git or Rust needed. Updates: the app checks for new versions and offers **Update App** in Settings → About; every update is signature-checked.

**Build it yourself instead** (optional): install [Git for Windows](https://git-scm.com/download/win), [Java 17 or newer](https://adoptium.net) and [Rust](https://rustup.rs), download this code (**Code → Download ZIP** at the top of this page, or the **-source.zip** in each release), and double-click **`install.cmd`**. The first run takes about 10 minutes (it builds Bitwarden's SDK). Your copy keeps receiving the official updates, and your settings are kept.

Signing in: if your Bitwarden account says the password is wrong but it works on the web, check the email is exactly the account's (e.g. `@proton.me` and `@protonmail.com` are different to Bitwarden), or use **Sign In with an API Key**.

## Features

- **Risk profiles: three Bitwarden accounts, so a breach of one doesn't reach the others.** *Verified* (accounts in your real name: banking, school, government), *Verified Alias* (alias emails, but your real payment or phone: gaming, shopping) and *Pseudonym* (nothing that leads back to you: forums, social media). Each has its own sign-in, master password, device id, network connection, website-icon server and personas, and only the profile on screen syncs, so Bitwarden can't link them through this device. Switch between them at the top of the window. Lock locks all of them; the audit flags any real info in the Pseudonym profile, and any relay account (same API token or catch-all domain) used by two profiles; SudoVault also refuses to add one. A vault from an older version becomes *Verified Alias*.
- **Personas → Profiles → Accounts → Items.** A persona is who you present as: an alter ego (e.g. *John Doe*) or a whole area (e.g. *Gaming*). It holds profiles, the parts of that life (e.g. *Gaming*, *Financial*), so a breach or a link in one stays inside it. A profile holds accounts (e.g. *Xbox*, *Discord*), and an account holds **logins, cards, identities and notes**, each of which can carry **encrypted file attachments** (recovery codes, receipts, passport/booking PDFs, …). Personas and profiles share one creator card: built-in starting points, SudoVault's icons, an emoji or initials, a colour and master-password re-prompt. Drag to reorder any of them, and move a profile to another persona with its accounts and items.
- **Favorites, Undo and theme.** Star any item to pin it in the Favorites strip on Home (it's Bitwarden's own favorite flag, so the star syncs to every Bitwarden app). Moving an item to the trash offers **Undo**; closing an editor with unsaved changes asks before discarding them. Choose Light, Dark or Match System under Settings → Appearance. Password fields and the generator show an offline strength meter.
- **One alias per site** from the email relay of your choice (per persona, profile or account), hosted or self-hosted: Addy.io, SimpleLogin, DuckDuckGo, Firefox Relay, Fastmail, Forward Email, a catch-all domain on your own mail server, +subaddressing, or manual. A **kill switch** disables or deletes aliases per login, account, profile or persona (where the relay has an API).
- **Delete the account at the site, too.** The kill switch stops the mail, but the account still exists. **Delete Account at Site** (a login's ⋯ menu) links the site's deletion page from [JustDeleteMe](https://justdeleteme.xyz)'s directory, built into the app, so nothing is looked up online. It shows how hard deletion is there and, for sites that delete by email, the address and a message to copy. It opens the page in the persona's own browser. Mark the request **Requested**, then **Confirm Account Deleted** once the site says it's gone: the date is recorded on the login and it moves to the trash. The audit flags requests still unconfirmed after 30 days, and logins whose alias was deleted while the account lives on.
- **Import from Bitwarden.** Logins SudoVault doesn't manage yet are imported a folder at a time. Each folder becomes a profile in a persona (a folder *Gaming/Consoles* becomes *Gaming › Consoles*; type an existing persona's name to add to it), and each website in it becomes an account. Sign-in subdomains like *account.xbox.com* join *xbox.com*; cards and notes join the account they name. Items move into SudoVault's folders and stay readable in every Bitwarden app. Passkey and Organization items are only moved, never re-encrypted.
- **Mint an identity at signup.** Make the alias where you sign up, so you never fall back to your real email. **New Identity** (Personas page, or **Ctrl+Alt+M** from anywhere on Windows) takes the site (filled in from the clipboard if you copied its address) and a persona › profile, then mints an alias with that profile's relay, generates a password and saves the login in the site's account, creating the account if needed. The alias is copied, ready to paste. On Android, choose SudoVault as the autofill service: sign-in and sign-up forms offer **SudoVault**, which unlocks if needed and fills a saved login for the site, or mints a new alias and password in a persona and fills them in.
- **Alias status from the relay.** Every 6 hours while a profile is open and on screen, SudoVault asks Addy.io and SimpleLogin for each alias's real state. Any alias turned off or deleted in the relay's own website or app is flagged in the Audit. **Update Vault to Match** records the relay's status. Turn it off, or check now, in the Audit tab.
- **Leak detection per alias.** Each alias belongs to one site, so mail to it from anyone else means that site leaked, sold or lost your address. The same check asks who has mailed each alias, and the Audit tab (and the login itself) shows e.g. *Discord's alias got mail from 3 unknown senders*. Mail from the site's own domains is expected (including the extra domains JustDeleteMe lists for it), and so is anyone you've written to from the alias. **Kill & Replace** makes a new alias, puts it on the login, deactivates the leaked one (Undo brings it back) and copies the new address. The login then reminds you to change your email at the site. **Not a Leak** stops flagging a sender for that login. SimpleLogin shows every sender. Addy.io's API doesn't list senders, so SudoVault only sees senders of mail that bounced or was quarantined there, and leaks can be missed.
- **Blast radius.** The Audit tab maps each recovery chain: the inbox every relay forwards to, and how many accounts (across all personas in the profile) a takeover of that inbox could reset. It flags an inbox without two-step login (High once it can reset 10 or more accounts) and two-step keys for your vault, relay, mailbox or financial accounts kept in this same vault. Addy.io and SimpleLogin report their inboxes; for other relays, enter *Forwards To* in the relay settings. Profiles that forward into the same inbox, or into an inbox whose login sits in another profile, are flagged too; only fingerprints are kept, so locked profiles still count.
- **Tell the relay less.** A relay option stops new aliases from carrying the site's name, and *Remove Site Names from Existing Aliases* clears the notes already there (Addy.io and SimpleLogin). SimpleLogin still keeps its own record of where an alias was used; its API can't clear that.
- **Canary aliases.** An alias you use nowhere. Any mail to it means your relay account or alias list was exposed. Works fully on Addy.io and SimpleLogin through their mail counters.
- **Timing warning.** Signing up as two personas within 30 minutes can link them by time and network; the sign-up screens say so. It is kept in memory only, and skipped when the persona opens in Tor Browser.
- **Export a persona.** A Markdown summary of one persona, to save or copy for review or handover: its profiles, accounts, logins (site, alias, alias status, relay, 2FA method) and the real info linked to it. Usernames, bios and real info are optional. It never contains passwords, 2FA keys, card numbers, recovery codes or notes.
- **Generators:** passwords (length, character sets, minimum counts), word passphrases, and usernames/aliases (random word, subaddress, catch-all, forwarded).
- **Any browser per persona, profile or account, per device:** Chromium-family profiles (Brave, Chrome, Edge, Vivaldi, Chromium), Firefox-family profiles (Firefox, LibreWolf), Mullvad/Tor Browser, any custom command on desktop; any installed browser app on Android; the default browser or a browser app's URL scheme on iOS.
- **Live 2FA codes** for logins that store an authenticator key.
- **Search** across personas, profiles, accounts and items (on-device), a **Trash** with restore / delete forever (optionally deactivating a login's alias as it goes), and **password history** per login.
- **Auto-lock** after 1–60 minutes idle and/or when the window is minimized / the app is left (per device).
- **Audit**: shared aliases, weak, reused or `http://` logins, plus on-demand online checks: breached passwords via Have I Been Pwned (only a 5-character SHA-1 prefix is sent); **breached sites**, from Have I Been Pwned's public list of breached companies, downloaded whole and matched against your logins' websites on the device (a login is flagged until its password changes after the breach was published, or you mark it reviewed, which syncs as the field `breach_reviewed_at`); and sites offering authenticator 2FA you haven't set up (2fa.directory).

## How the vault is accessed

Vault crypto runs in **Bitwarden's own Rust SDK** ([`sdk-internal`](https://github.com/bitwarden/sdk-internal)), which Bitwarden's mobile apps use, through its UniFFI bindings:

| | |
|---|---|
| Master-password login hash, unlock (V1/V2 accounts), item & folder encryption, attachments, generators, TOTP | Bitwarden SDK, on the device |
| Sign-in, sync, saving items/folders, attachment upload/download | SudoPersona's own HTTPS client ([BitwardenApi.kt](composeApp/src/commonMain/kotlin/app/sudopersona/bitwarden/BitwardenApi.kt)) |

Everything SudoPersona writes is a normal Bitwarden item, readable and editable in any Bitwarden app:

| SudoPersona | In your vault |
|---|---|
| Persona *John Doe* | folder `SudoPersona/John Doe` |
| Profile *Gaming* | folder `SudoPersona/John Doe/Gaming` (shown nested) |
| Account *Discord* | folder `SudoPersona/John Doe/Gaming/Discord` |
| Login / Card / Identity / Note | items of those Bitwarden types, plus custom fields `persona`, `profile`, `account`, `email_relay`, `alias_id`, `alias_status`, `alias_changed_at` |
| Personas, profiles, accounts, their order, relay settings & API tokens | encrypted secure notes in `SudoPersona/Settings` (they sync to all your devices) |

Per-device only: the browser chosen for each persona, and for any profile that overrides it (paths and apps differ per device).

Vaults from versions before profiles are moved the first time this version unlocks them: each persona gets one profile named after it, holding its former profiles (now accounts), and their folders are renamed to `Persona/Profile/Account` in Bitwarden. **Update SudoVault on every device**: an older version doesn't understand the new layout and shows those personas as empty.

**Account deletion pages** come from [JustDeleteMe](https://github.com/jdm-contrib/jdm) (MIT License, see `composeApp/data/justdeleteme/LICENSE`). A trimmed copy is kept in the repo and refreshed by `scripts\update-sdk.cmd` (or `gradlew updateJustDeleteMe`).

**Licensing.** `sdk-internal` is dual-licensed (GPL-3.0 or the Bitwarden SDK License), except `bitwarden_license/` (commercial only). SudoPersona uses it under **GPL-3.0** and builds only `-p bitwarden-uniffi` with `--cfg bitwarden_ensure_non_commercial`, which makes the build **fail** if any commercial crate is ever pulled in. SudoPersona is not affiliated with Bitwarden, Inc.

## Sign-in

Choose **Bitwarden cloud** (US/EU) or a **self-hosted server** (no bitwarden.com account needed). Then email + master password, the two-step code if asked (authenticator, email, YubiKey OTP), or the new-device code; or sign in with a **personal API key**. The master password never leaves the device; only the SDK-derived login hash is sent.

## Build

Requirements: JDK 17+, Rust (the SDK pins its toolchain; `rustup` installs it automatically). For Android also the Android SDK + NDK and `cargo-ndk`. For iOS a Mac with Xcode.

```bash
git clone --depth 1 https://github.com/bitwarden/sdk-internal third_party/sdk-internal   # pin the commit you audited
bash scripts/build-sdk.sh desktop     # SDK for this OS + JVM bindings
bash scripts/build-sdk.sh android     # SDK for arm64-v8a/armeabi-v7a/x86_64 + Android bindings

./gradlew :composeApp:run                    # desktop app
./gradlew :composeApp:desktopTest            # tests (incl. offline round trips through the real SDK)
./gradlew :composeApp:assembleDebug          # Android APK
./gradlew :composeApp:packageMsi             # Windows installer (also packageDeb / packageRpm on Linux)
```

## Packaging

On Windows, double-click or run these from the project folder:

| What | Command | Makes |
|---|---|---|
| Try a change | `scripts\run.cmd` | opens the app straight from the code (no install, no version change) |
| The app | `scripts\build.cmd` | `composeApp\build\compose\binaries\main\app\SudoVault\SudoVault.exe`, runs without installing (`scripts\run.cmd built` opens it) |
| The installer | `scripts\package.cmd bump` | raises the version (1.0.0 → 1.0.1), runs the tests, makes `dist\SudoVault.msi` (the same file name every time; the version is inside it) |

Install a new MSI over the old one to update: it replaces it in place, settings kept. Windows only upgrades to a **higher** version, so use `bump` for every installer you install or hand out (`scripts\package.cmd` alone rebuilds the current version; `notest` skips the tests). The version is `appVersion` in `gradle.properties`.

`scripts/package.sh` builds the SDK, runs the tests and puts this OS's installers in `composeApp/build/release/<version>/`:

```bash
bash scripts/package.sh                                    # installers only
bash scripts/package.sh --base-url https://<host>/sudovault --notes "What changed"   # + signed update manifest
bash scripts/package.sh --skip-sdk --skip-tests            # reuse the last SDK build
```

| Installer | Built on | Installs |
|---|---|---|
| `SudoVault-<v>.msi` | Windows (WiX is downloaded by the build) | Per user, in `%LOCALAPPDATA%\SudoVault`: no admin prompt. Start-menu entry and desktop shortcut. Upgrades in place (fixed `upgradeUuid`). |
| `sudovault_<v>-1_amd64.deb` | Linux (`dpkg-deb`, `fakeroot`) | `/opt/sudovault`, with a menu entry. |
| `sudovault-<v>-1.x86_64.rpm` | Linux (`rpmbuild`) | `/opt/sudovault`, with a menu entry. |
| `SudoVault-<v>.apk` | Any (Android SDK) | Only when release signing is configured (below). |

Each installer carries its own Java runtime, so users need nothing else. jpackage can't cross-build: run the script on Windows and on Linux, copy the files into one `build/release/<version>/` folder, then run `bash scripts/package.sh --manifest-only --base-url …` there.

Android release signing: put these in `~/.gradle/gradle.properties` (not in the repo), and sign every release with the same keystore. Android refuses updates signed with a different key.

```properties
androidKeystore=/path/to/sudovault-release.jks
androidKeystorePassword=…
androidKeyAlias=sudovault
androidKeyPassword=…        # defaults to the keystore password
```

Optional: `debMaintainer=Name <email>` sets the .deb maintainer field. App icons are in `composeApp/packaging/` (`icon.ico` for Windows, `icon.png` for Linux and the window icon, copied to `src/desktopMain/resources/`).

`scripts/build-sdk.sh` also applies `omit_checksums` to every SDK crate. That is Bitwarden's own workaround for [uniffi-rs#2740](https://github.com/mozilla/uniffi-rs/issues/2740), and upstream misses it on `bitwarden-api-base`, which otherwise makes the bindings fail to load.

### iOS

On iOS the SDK's bindings are Swift (`BitwardenSDK`), which Kotlin can't call directly. The Kotlin side is done: [`IosSdk`](composeApp/src/iosMain/kotlin/app/sudopersona/ios/IosSdk.kt) is a small callback interface the iOS app implements in Swift and registers in `IosSdkRegistry` before calling `MainViewController()`. The Swift implementation mirrors [`SdkVaultCore.kt`](composeApp/src/sdkJvm/kotlin/app/sudopersona/sdk/SdkVaultCore.kt) using Bitwarden's Swift package. **Status: not yet built** (it needs a Mac). File attachments on iOS also wait for a document-picker bridge.

## Updates

**Settings → About → Update App** (and a banner on the sign-in screens when a newer version exists or Bitwarden refuses this version) checks a signed manifest, downloads the build for the device, checks it, and installs it:

| Platform | What the user sees |
|---|---|
| Windows | Nothing to do: the app closes, the per-user MSI upgrades quietly (progress bar only, no admin prompt) and the new version starts. |
| Linux | The system package installer opens (it asks for the password; .deb/.rpm need root). |
| Android | Android's own "Update this app?" confirmation (required for apps outside the Play Store). |
| iOS | No button: App Store only. |

The Bitwarden SDK is compiled into the app, so a newer SDK always arrives as a new app version.

Nothing is installed unless the manifest's signature verifies against the public key built into the app (`updatePublicKey`), and the download matches the SHA-256 in that signed manifest. Updates must come over `https://`.

### Publishing an update

Publishing is done by `scripts\release.ps1` with the publisher's signing key: it raises the version, tests, builds the MSI, signs the manifest, uploads the code with a version tag, and publishes a GitHub release on `releasesRepo` with the installer, the manifest and the release's full source code (`SudoVault-<version>-source.zip`). The repo must be public for people to download it and for installed apps to see updates.

The manual steps, for other hosts. One-time setup:

```bash
./gradlew :composeApp:generateUpdateKey      # writes ~/.sudopersona-release/update-signing-key.p8, prints the public key
```

Back the private key up offline. If it is lost, installed copies can never accept another update. Then set these in `gradle.properties`:

```properties
updatePublicKey=<printed public key>
updateManifestUrl=https://<your host>/sudopersona/manifest.json
```

Each release:

1. Bump `appVersion` in `gradle.properties` (e.g. `1.0.1`). It drives the Android version and the installer versions.
2. Run `bash scripts/package.sh --base-url https://<host>/sudovault --notes "What changed"` (see [Packaging](#packaging)). It builds the installers into `composeApp/build/release/<version>/`, then writes `manifest.json` (each file's URL and SHA-256, plus the SDK commit) and signs it as `manifest.json.sig`. With builds from several OSes, gather them in that folder and run it with `--manifest-only`.
3. Upload everything in that folder to `--base-url`. Upload `manifest.json` and `manifest.json.sig` last.

The manifest looks like this (`./gradlew :composeApp:signUpdateManifest -Pmanifest=…` still signs a hand-written one):

```json
{ "version": "1.0.1", "notes": "What changed", "sdkCommit": "<sdk-internal commit>",
  "assets": {
    "windows-msi": { "url": "https://<host>/sudovault/SudoVault-1.0.1.msi", "sha256": "…" },
    "linux-deb":   { "url": "https://<host>/sudovault/sudovault_1.0.1-1_amd64.deb", "sha256": "…" },
    "linux-rpm":   { "url": "https://<host>/sudovault/sudovault-1.0.1-1.x86_64.rpm", "sha256": "…" },
    "android-apk": { "url": "https://<host>/sudovault/SudoVault-1.0.1.apk", "sha256": "…" } } }
```

## Security notes

- Nothing decrypted is written to disk. The local account file holds the server address, email, the *encrypted* user/private keys and the refresh token, like the Bitwarden CLI's `data.json`. The refresh token is sealed with a key the OS keeps for your user on this device (DPAPI on Windows, the Keychain on macOS, the Secret Service keyring on Linux, the Android Keystore; not yet on iOS), so a copied data folder can't sign in anywhere else. It's app-private, and excluded from Android backups.
- Passwords copied to the clipboard are cleared after 30 s, marked sensitive on Android 13+, and set local-only with an expiry on iOS. Android blocks screenshots of the app.
- **Website icons** come from your account's own icon service, as in Bitwarden's apps: `icons.bitwarden.net` / `icons.bitwarden.eu`, or `/icons` on a self-hosted server. Only the hostname is sent. Requests carry no auth, cookies or device headers. Redirects are refused, so a Vaultwarden that forwards icon requests to Google or DuckDuckGo shows letter tiles instead. Private, IP and `.onion` hosts are never sent. Icons are held in memory only and cleared on lock. Turn them off in Settings → General.
- Personas with **re-prompt** ask for the master password before showing or copying secrets (checked against a local hash held in memory while unlocked).
- Items holding **passkeys** are never rewritten by SudoPersona; it can't round-trip them yet.
- Items in **Bitwarden Organizations** aren't shown or modified yet; SudoPersona works with your personal vault.
- File attachments need **Bitwarden Premium** on bitwarden.com; Vaultwarden allows them.

## Layout

- `composeApp/src/commonMain`: shared UI and logic (Bitwarden API, relays, personas, generators UI)
- `composeApp/src/sdkJvm`: Bitwarden SDK adapter, compiled for Android and desktop
- `composeApp/src/desktopMain`, `androidMain`, `iosMain`: platform pieces (storage, clipboard, browsers, files)
- `composeApp/sdk`: generated SDK bindings and native libraries (from `scripts/build-sdk.sh`, not committed)
- `third_party/sdk-internal`: Bitwarden's SDK source (pinned clone, not committed)
