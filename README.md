<div align="center">
<img src="img/authmebia_logo.png" width="64" alt="authmebia" />

# authmebia

An addon for AuthMe Reloaded that replaces dialog-based login and register prompts of authme reloaded with dialog customizable.It same a addons Qol :P for auth in your server

[GitHub](https://github.com/Mytai20100/authmebia)
</div>

---
- **Video showcase:**

- [![https://youtu.be/0VmRv_lDInQ?si=NDVmErnb1rLIJTiu](https://i.ytimg.com/vi/0VmRv_lDInQ/hq720.jpg)](https://youtu.be/0VmRv_lDInQ?si=NDVmErnb1rLIJTiu)

---

<details>
<summary>Login</summary>

![Login dialog](img/screen_login.png)

</details>

<details>
<summary>Register</summary>

![Register dialog](img/screen_register.png)

</details>

<details>
<summary>Rules</summary>

![Rules dialog](img/screen_rule.png)

</details>

<details>
<summary>Captcha</summary>

![Captcha dialog](img/screen_captcha.png)

</details>

<details>
<summary>2FA</summary>

![2FA dialog](img/screen_2fa.png)

</details>

<details>
<summary>Email Verification</summary>

![Email verification dialog](img/screen_email.png)

</details>

<details>
<summary>Add Email</summary>

![Add email dialog](img/screen_addemail.png)

</details>

<details>
<summary>Password Recovery</summary>

![Password recovery dialog](img/screen_recovery.png)

</details>

<details>
<summary>Forgot Password but email not found dialog</summary>

![Forgot Password but email not found dialog](img/screen_emailnah.png)

</details>

<details>
<summary>Login Timeout</summary>

![Login timeout dialog](img/screen_timeoutlogin.png)

</details>

<details>
<summary>Buttons / Links</summary>

![Buttons and link buttons](img/screen_buttons.png)

</details>

<details>
<summary>Settings</summary>

![Settings](img/screen_settings.png)

</details>

<details>
<summary>Config</summary>

![config](img/screen_config.png)

</details>

---

## Why I need it ?
- bia cooked for admin realy wanna custom simple dialogs of authme reload
- It provide a new experience login / register better than command

## But authme reload (itself already have dialog for login / register).
- I think future authme reload will have full feature of bia :D so project can die or NOT :P

## Security
- If u worry abt security of authmebia , u can don't use auto login of bia .
- Or hand premium/Bedrock verification to a dedicated plugin: `auto.fastlogin: true` makes FastLogin / FastLoginPlus do it instead of AuthMeBia (see Features).

---

| Requirement      | Version  | Reason                                                  |
|------------------|----------|---------------------------------------------------------|
| Minecraft client | 1.21.6+  | Client Can render dialogs                               |
| Paper            | ✔        |                                                         |
| Folia            | ✔        |                                                         |
| Java             | 21-25    |                                                         |
| AuthMe Reloaded  | 6.0.1+   | Can load full features of authmebia                     |
| ViaVersion       | Optional | Detect old-client , fallback to command login /register | 

**Optional, only needed for specific features:**
- Floodgate/geyser — required for `auto.bedrock_autologin` and the Bedrock dialog (`dialog.bedrock`)
- FastLogin or FastLoginPlus — only needed if `auto.fastlogin` is enabled, which hands premium/Bedrock verification over to one of them
- ItemsAdder / NexoMC / Oraxen — only needed if the corresponding `integrations.*` entry is enabled
- PlaceholderAPI — only needed if you want `%placeholder%` expansions inside config.yml/lang text; without it, `{player}` substitution and MiniMessage formatting still work normally

---

## Features

**Dialog modes**
- Pre-spawn dialog mode: the login or register window blocks the connection phase, so the player spawns already authenticated
- Post-spawn dialog mode: the window appears after the player joins the world
- Three auth input modes: password text field, numeric PIN grid, or per-digit slider
- **Old-client numpad/slider fallback**: clients whose protocol version can't render dialogs at all (pre-1.21.6) get an inventory-GUI numpad/slider instead when `auth_mode.mode` is `pin` or `slider`, since there's otherwise no way to type a code through AuthMe's plain chat commands. Works post-spawn only; uses the exact same wrong-code/attempt-limit/2FA logic as the normal PIN/slider dialog
- Button layout switch (`dialog.button_layout`): arrange the main action buttons vertically (stacked) or horizontally (side by side) in both the register and login dialogs

**Authentication**
- Premium bypass: players whose UUID matches a premium account stored in AuthMe are detected automatically and skip all dialogs of authmebia.
- **Premium auto-login** (`auto.premium_autologin`, off by default) + **Premium password-set** (`premium.enabled`, on by default): Goes a step further than the premium bypass above. Bia does not perform its own premium authentication or independently verify accounts with Mojang. Instead, it uses the premium authentication API provided by AuthMe Reload since version 6.0.0. Bia detects UUID v4 to determine when this API should be used, then handles the account setup process automatically: it calls `forceRegister` with a randomly generated password if the player is not registered yet, followed by `forceLogin`. Bia then uses AuthMe Reload's API to set the account's password and mark it as a premium account. No login or registration dialog is displayed during this process. Afterward, a one-time mandatory password-set dialog is displayed, requiring the player to set their own AuthMe password — **only on first registration** (`!registered`); returning players no longer see it on every login. Set `premium.enabled: false` to disable the prompt entirely and keep the internal placeholder. Once completed, all subsequent premium authentication is handled by AuthMe Reload itself, without Bia displaying any further login dialogs. Manageable via `/bia settings` (Auto-login → Premium password-set) and `/bia config` (premium section).
- **Bedrock auto-login** (`auto.bedrock_autologin`, off by default): the same automatic login, but for Bedrock players connecting through Geyser/Floodgate. `auto.bedrock_mode` controls how much this trusts: `link` (default, safe) only applies if Floodgate reports the player's account as linked to a verified Java premium account; `geyser` (opt-in, unsafe unless Geyser's own online auth-type is enabled.But it unsafe when u config in geyser auth-type: offline ) trusts any Bedrock/Geyser connection with no linked-account check at all
- **Bedrock dialog support**: Bedrock players see the same register/login/recover/rule/captcha/custom_screen dialogs as Java players, reusing all the same logic. `dialog.bedrock` lets you optionally override button width, input width, and the auth input mode (password/PIN/slider) just for Bedrock clients, since some Bedrock devices have a smaller usable dialog area
- **Session auto-login** (`auto.session_autologin`, on by default): skips the dialog for a returning player that AuthMe's own session feature (`settings.sessions.enabled`/`timeout` in AuthMe's own config.yml) would already authenticate. The check is delegated to AuthMe's own `SessionService#hasValidSession(name, ip)` — the same side-effect-free call AuthMe's pre-join dialog flow uses to decide whether to skip its own dialog — so it matches AuthMe's skip exactly (IP-change and timeout branches included) and works the same on localhost, LAN and behind a proxy. If that call cannot be reached, AuthMeBia falls back to its own last-login comparison, and that fallback refuses loopback/private addresses because behind a proxy every player shares one and an IP match would let anyone reuse another player's session. Has no effect at all unless AuthMe's own session feature is also enabled. AuthMeBia only ever skips its own dialog; AuthMe still makes the real authentication decision.
- **FastLogin delegation** (`auto.fastlogin`, off by default): lets [FastLogin](https://github.com/games647/FastLogin) or its fork [FastLoginPlus](https://github.com/Hayston1001/FastLoginPlus) verify premium and Bedrock players instead of AuthMeBia's own `auto.premium_autologin` / `auto.bedrock_autologin`. While it is on, those two flags and `auto.bedrock_mode` are ignored, so nothing is verified twice. AuthMeBia then shows no pre-join dialog at all, because FastLogin can only call AuthMe's `forceLogin` after the player has joined; after join it waits about two seconds for AuthMe to report a login and only falls back to the normal post-join dialog if none arrives (cracked player, or AuthMe refusing the login). AuthMeBia never calls into either plugin — it only checks that one is enabled and lets AuthMe's own login event drive the decision, so no API dependency or shading is involved. With the flag on and neither plugin installed, the flag does nothing and a warning is logged at startup.
- **Registration per-IP limit** — respects AuthMe `settings.restrictions.maxRegPerIp`. AuthMe's own `/register` checks the limit, but `forceRegister`/`registerPlayer` (used by the dialog) skip it. AuthMeBia mirrors the check by reading `settings.restrictions.maxRegPerIp` (default `1` in AuthMe) and querying `DataSource.getAllAuthsByIp(ip)` before creating an account; loopback IPs and players with `authme.allowmultipleaccounts` are exempt, exactly as in `AsyncRegister.isPlayerIpAllowedToRegister`. If the limit is exceeded, the player is disconnected with the same message AuthMe would show (`error.max_registration`). This applies to password/PIN/slider registration in both pre-join (blocking) and post-join (in-game) dialog modes, and to email-verified registration that eventually calls `registerAndLogin`.
- TOTP / 2FA dialog for players who have an authenticator app set up in AuthMe. The check is always enforced when AuthMe has a TOTP key on the account; `totp_2fa.enabled` only styles the dialog, it cannot switch the check off
- Captcha dialog synced with AuthMe's captcha setting.But so bad if bot use old procotol bia cannot show captcha :D . ( Fun feature)
- Email verification dialog on registration (reuses AuthMe's SMTP config). Once the code is accepted the address is stored on the account and the player is marked verified for this session with AuthMe's own `VerificationCodeManager`, so `/unreg`, `/changepassword` and `/email` do not ask for a second code. The address is persisted once for every path, including registration that finishes through `forceLogin` because AuthMe's `LoginEvent` did not arrive in time
- **Email without verification** (`dialog.register.email_add_nonverify`): asks for an email during registration and stores it on the AuthMe account as already verified, without sending a code or showing the verification dialog. Works even when `email.enabled` is false
- **"Forgot Password?"**: a button on the login dialog lets players reset their own password without an admin. It looks up the email already on authme (set during email-verified registration or with `email_add_nonverify`), sends a reset code to it through AuthMe's SMTP config, and |  once the code is verified — shows the same reset dialog used for admin-forced recovery. Accounts with no email on file are told to contact an admin instead
- **Unregister verification dialog** (`email.unregister_verify`, on by default): when a player with an email on file runs `/unreg` or `/unregister`, AuthMeBia checks the password itself and then sends the code and shows the same kind of verify dialog used by forgot password instead of AuthMe's chat-based `/email code` flow. A wrong password is reported immediately and no code is mailed, unlike AuthMe's own `/unreg`, which mails the code before it reaches its password check. After the code is verified the account is removed with `forceUnregister`; the original command is never replayed, so the password does not travel the command pipeline. Requires AuthMe's SMTP settings and does not depend on `email.enabled`
- Admin-forced password recovery: use `/bia recover <player>` to flag an account; the player is shown a reset dialog on their next login or immediately if they are already online. The reset dialog now follows `auth_mode.mode` (password/PIN/slider), matching the register and login dialogs instead of always showing a text field. A flag expires after `recover.flag_ttl_minutes` (default 15; `0` disables), and flags written by an older version without a timestamp count as expired
- Server rules agreement checkbox shown to new players before their account is created
- Login attempt limit (`attempts.login`) with kick after too many wrong passwords
- OTP / 2FA attempt limit (`attempts.otp`) with kick after too many wrong 2FA, forgot-password or registration codes
- Email code escalation (`attempts.email`): each exhausted code dialog kicks the player and counts as one offense; after `ban_after_offenses` the offending IP is temporarily banned instead, with escalating durations. Offenses persist across restarts and are forgiven after `offense_reset_minutes`
- Login timeout with optional kick or re-show of the dialog
- IP ban with escalating ban durations after repeated failed logins across sessions.Only dialogs of bia

**Notifications**
- Discord webhook notifications on registration (`discord.*`), sent as Components V2 messages with an optional title, separator, and the player's skin as a thumbnail. The head is rendered from the player's profile texture, or on offline-mode servers without a skin plugin it is looked up on the Mojang API by name, and uploaded with the message, so no third-party avatar service is needed
- Custom notifications (`notifications.toasts`): show the small achievement popup in the corner of the screen on `first_register`, `first_login`, `first_message`, or `first_advancement`, with a configurable title, description, item icon, sound, and advancement frame (`task`/`goal`/`challenge`).
- `/bia notifier <toast> <player> show [seconds]` lets an admin preview any configured toast on an online player without touching its persisted "already shown" state, so testing never affects whether it fires for real later
- **Custom titles** (`custom_titles` + `<titles:name>`): define named title/subtitle/actionbar entries with their own delay, then play them from `titles_scripts` on login, register, recover, or custom screens. Use `/bia titles <title> <player> show [seconds]` to preview one entry on an online player; `[seconds]` optionally overrides its delay

**Third-party item plugin integrations**
- Optional, self-checking integrations with ItemsAdder, NexoMC, and Oraxen (`integrations.*`, all off by default). Each one only activates if the corresponding plugin is actually installed and its API is loadable; if it isn't, the integration quietly disables itself without affecting login/registration in any way

**Admin tools**
- Bypass list: players added with `/bia add` skip all dialogs of bia and fall back to AuthMe's own commands
- Custom screens: define any number of dialog windows in config.yml and push them to any online player with `/bia screen <id> [player]`, or auto-show them on join with `trigger: postjoin`/`trigger: prejoin` instead of only on command. Screens with the same trigger run sequentially in config order: prejoin screens block until each server-side button click (with a 30-second safety timeout if the client never responds), and postjoin screens queue one after another instead of replacing each other; `open_url`/`copy` and ESC do not advance the queue. Screens can include an optional agreement checkbox (`checkbox_label`/`checkbox_action`) that permanently suppresses the screen for a player once ticked and dismissed; reset it with `/bia screen reset <player> [id]`
- **Dialog links** (`<custom_screen:ID>` / `<custom_menu:ID>` in a button's `action`): point a button at another custom screen or at a registered custom menu, so screens can form a menu tree. A tag that names a missing (or disabled) entry, or one that opens its own screen, is dropped with a single console warning at startup and on `/bia reload`, so clicking can never fail. The checkbox's "do not show again" flag never blocks an explicit click, and since vanilla dialogs have no history, a Back button is just another tag
- **Button `position`** (`top` / `bottom` / a number / `row:col`, plus `footer` for `links.buttons`): place a `links.buttons` entry or a custom screen/menu button above or below the main cluster, at an exact slot, or in a specific grid cell, without reordering the config
- **Custom menus** (`custom_menus`): register your own dialogs into the vanilla pause screen and/or the Quick Actions menu. Each entry has a `target` (`pause` default, `quick_actions`, or `both`), a title (`external_title` is the label shown in the pause button/options list before opening), body text and the usual buttons (`close`, `open_url`, `copy`, `command`, plus the same `<custom_screen:ID>` / `<custom_menu:ID>` dialog tags — `console` is not available here). They are registered at server startup, so a restart is required after editing (no `/bia reload`); their own title/content take no placeholders, but a screen they open is built on click and does. Requires Paper 1.21.7+; on older servers the entries are skipped with one startup warning. When several `pause` entries exist, the pause button opens the vanilla "Custom Options" picker instead of a single menu
- Debug commands: preview individual dialogs in-game without going through the full login flow
- `/bia look <ip|player>` shows IPinfo data for an address or UUID/type information for a player name; the free IPinfo JSON endpoint works without configuration
- `/bia settings` edits common options in category sub-dialogs; saving reloads config and lang immediately. Auto-login has the session, premium, Bedrock and FastLogin toggles; Security also has quick toggles for email collection without verification (`dialog.register.email_add_nonverify`), the `/unreg` email-code dialog, the `attempts.login` / `attempts.otp` limits and the temporary IP ban; Appearance has the register/login reminder titles (`dialog.register.notice.enabled` / `dialog.login.notice.enabled`)
- `/bia config` edits config.yml in a dialog. Large files open a paged section picker (`<- Prev` / `Next ->`), and sections such as `dialog` open their own list of keys so `dialog.register.*` and `dialog.login.*` can be edited directly instead of typing the whole block by hand
- Startup checks that warn in the console when AuthMe's own built-in dialog (`settings.registration.dialog.preJoin/postJoin.enable`) is also enabled (two dialogs at once), when `auto.fastlogin` is on but neither FastLogin nor FastLoginPlus is installed, when `custom_menus` is configured on a server without a dialog registry, and when a configured PIN/slider length is below AuthMe's `minPasswordLength`

**Linking dialogs and moving buttons**

Inside any `custom_screens` entry — and inside a `custom_menus` entry — a
button can open another screen or a registered menu, and any button can be
moved with `position`:

```yaml
custom_screens:
  - id: main_menu
    enabled: true
    trigger: command
    title: "<gold>Menu</gold>"
    buttons:
      - label: "<aqua>Rules</aqua>"
        action: "<custom_screen:rules>"     # open another custom_screens entry
      - label: "<gold>Server Menu</gold>"
        action: "<custom_menu:server_menu>" # open a registered custom_menus entry
        position: top                       # top / bottom / 1-based number / row:col
```

Going back needs its own button, because a dialog has no history — put it on
the child screen (a button can never point at the screen it sits on):

```yaml
  - id: rules
    enabled: true
    trigger: command
    title: "<gold>Rules</gold>"
    content: "<gray>Be nice.</gray>"
    buttons:
      - label: "<gray>Back</gray>"
        action: "<custom_screen:main_menu>"
```

- In a `custom_screens` entry both tags are resolved when the dialog is built, so an id that does not exist (or a disabled screen), or a button that opens the same screen it sits on, only drops that one button with a single console warning. The warnings are printed at startup and on `/bia reload`, and clicking can never fail.
- In a `custom_menus` entry a tag is resolved when the button is clicked instead, because the menu is registered before any player exists. A target that has since disappeared is warned about once and does nothing, and a screen it opens is read from the current config, so `/bia reload` edits apply.
- `action: open_screen` (or `open_menu`) with the id in `value:` is the same thing, if you prefer that style.
- The checkbox's "do not show again" flag never blocks an explicit click — it only suppresses the automatic `postjoin`/`prejoin` show.
- `<custom_menu:ID>` only works for a menu that was already registered when the server started (adding one needs a restart), and it is refused on a `prejoin` screen or on a screen inside a `postjoin` sequence, because a menu reports no dismissal back to the server and the remaining screens would never be reached.
- A menu's own title/content have no `{player}` or PlaceholderAPI, but a screen opened from it is built on click and resolves them normally.
- Vanilla dialogs have no history and ESC closes everything, so a Back button is just another `<custom_screen:ID>` tag on the child screen. A screen cannot point a button back at itself — that button is dropped.
- `position` accepts `top` (above Login/Register/Logout), `bottom` (below everything), a 1-based slot number, `row:col` (also `row,col` or `r2c1`) for an exact cell of the button grid, or — for `links.buttons` only — `footer` (also `separate` / `exit`) for the dialog's separate exit row. A grid cell widens the dialog to the widest column used, so `2:1` + `2:2` sit side by side on row 2. Only the first `footer` button gets the exit row; any further one falls back to `bottom` (on a custom screen or menu, `footer` just means `bottom`). Buttons without it keep the config order, so existing configs are unaffected. It has no effect inside `links.position: separated`, which already gives links their own group.

**Extras**
- **Custom inline icons** (`custom_icons` + `<icons:name>`): define named icons (atlas sprites, player heads, or full item icons) once in config.yml, then drop `<icons:name>` anywhere inside any dialog title, content, or button label to show it inline. Item-type icons can also be shown above a custom screen's content via that screen's `icon:` field
- Link buttons inside dialogs (open URL, copy to clipboard)
- Per-button click sounds: nearly every dialog button (submit, logout, agree, verify, resend, forgot password, custom screen buttons, etc.) can play its own Minecraft sound on click
- Welcome sent to the player after first login(like image canva in someone server discord) use wedhook of discord.
- ViaVersion support: players on older protocol versions fall back to AuthMe's normal flow automatically

---

## Commands

| Command | Permission | Description                                                                                                 |
|---|---|-------------------------------------------------------------------------------------------------------------|
| `/bia reload` | OP | Reload config and lang                                                                                      |
| `/bia info` | - | Show plugin version and status                                                                              |
| `/bia add <player>` | OP or `authmebia.bypass` | Add player to bypass dialog list                                                                            |
| `/bia rm <player>` | OP or `authmebia.bypass` | Remove player from bypass dialog list                                                                       |
| `/bia recover <player>` | OP or `bia.admin.recover` | Force password reset on next login                                                                          |
| `/bia screen <id> [player]` | OP | Show a custom screen to a player                                                                            |
| `/bia screen reset <player> [id]` | OP | Reset a player's "closed forever" checkbox for a custom screen (omit `id` to reset all screens)             |
| `/bia debug <feature> <value>` | OP | Test features in-game (`true`/`false`/`show`, or `register_first`/`register` for `discord`)                                   |
| `/bia notifier <toast> <player> show [seconds]` | OP | Preview a configured toast on an online player without affecting its once-per-player state                  |
| `/bia titles <title> <player> show [seconds]` | `authmebia.titles` | Preview a `custom_titles` entry on an online player; `[seconds]` optionally overrides its delay              |
| `/bia look <ip\|player>` | `authmebia.look` | Show IP or player information                                                                               |
| `/bia settings` | `authmebia.settings` | Edit common settings in a dialog                                                                            |
| `/bia config` | `authmebia.config` | Edit config.yml in a dialog                                                                                 |

Players with `authmebia.update` receive an in-game message when a newer release is found after the startup check or when they join.

`/bia config` refuses to edit `custom_screens` and `custom_menus` unless the sender also has `authmebia.config.commands`, since those entries can run commands. Granting it is equivalent to console access.

Debug features: `captcha`, `email`, `register`, `login`, `recover`, `rule`, `discord`.
Use `show` with `captcha` or `email` to preview those dialogs directly without going through the login flow.
`/bia debug rule true` shows the actual rule dialog in-game with the configured title, content, checkbox and button; ESC closes the preview (the real pre-join dialog cannot be closed with ESC), and agreeing there only prints a debug message.
`/bia debug discord <register_first|register>` sends a test notification to the configured webhook (ignores the `enabled` toggles, uses your own name and skin).

---

## AuthMe API used

AuthMeBia hooks into AuthMe Reloaded through reflection rather than a compile-time API dependency.So it can run on any old-authme version or any fork. 

| Class | Usage |
|---|---|
| `fr.xephi.authme.api.v3.AuthMeApi` | Core operations: isRegistered, forceLogin, forceRegister, forceLogout, forceUnregister, checkPassword, changePassword, isAuthenticated, registerPlayer, getLastIp, getLastLoginTime |
| `fr.xephi.authme.data.auth.PlayerAuth` | Read player data: isPremium, getPremiumUuid, getEmail, getTotpKey, setEmail |
| `fr.xephi.authme.data.auth.PlayerCache` | isAuthenticated(name) — used for in-memory authentication checks |
| `fr.xephi.authme.data.VerificationCodeManager` | Mirror AuthMe's `/unreg` check (`isVerificationRequired`) and mark the session verified after the dialog code is correct (`verify`) |
| `fr.xephi.authme.datasource.DataSource` | Fetch PlayerAuth records (getAuth), check `auto.session_autologin` state (hasSession), persist email changes (updateEmail), and enforce `settings.restrictions.maxRegPerIp` (getAllAuthsByIp) |
| `fr.xephi.authme.service.SessionService` | `hasValidSession(name, ip)` — the exact check AuthMe's own pre-join flow uses for `auto.session_autologin` |
| `fr.xephi.authme.data.TempbanManager` | Mirror AuthMe's `Security.tempban.*` for wrong-password tempbans |
| `fr.xephi.authme.data.captcha.LoginCaptchaManager` | Read AuthMe's login captcha state so the dialog can warn when it is bypassed |
| `fr.xephi.authme.service.ValidationService` | Apply AuthMe's password rules to dialog registrations and password changes (`ValidationResult` + `Messages` for the error text) |
| `fr.xephi.authme.mail.EmailService` | Check SMTP availability, send verification codes |
| `fr.xephi.authme.security.totp.TotpAuthenticator` | Verify TOTP codes for 2FA dialog (`checkCode(PlayerAuth, String)`) |
| `fr.xephi.authme.events.LoginEvent` | Detect successful login to complete async futures |
| `fr.xephi.authme.events.RegisterEvent` | Detect successful registration |
| `fr.xephi.authme.events.UnregisterByPlayerEvent` / `UnregisterByAdminEvent` | Reset per-session dialog state after an account is removed |
| `fr.xephi.authme.events.FailedLoginEvent` | Detect failed login |

AuthMeBia also optionally bridges to Floodgate's API the same way used in the AuthMe Reloaded API, only when `auto.bedrock_autologin` or a Bedrock dialog override is in use:

| Class | Usage |
|---|---|
| `org.geysermc.floodgate.api.FloodgateApi` | Detect Floodgate/Bedrock connections |
| `org.geysermc.floodgate.api.player.FloodgatePlayer` | Look up a Bedrock player's linked account |
| `org.geysermc.floodgate.util.LinkedPlayer` | Read the verified linked Java UUID, if any |

---

# Credit:
## [AuthMe/AuthMeReloaded](https://github.com/AuthMe/AuthMeReloaded)
Behavioral inspiration for pre-join connection handling and session validation.
The implementation in AuthMeBia is original and contains no AuthMeReloaded source code. :P

---

- **Statistics:**
  [![Graph](https://bstats.org/signatures/bukkit/authmebia.svg)](https://bstats.org/plugin/bukkit/authmebia/34912)

- **Or link** https://bstats.org/plugin/bukkit/authmebia/34912  
---

## Building from source

### Clone

```bash
git clone https://github.com/Mytai20100/authmebia.git
cd authmebia
```

### IntelliJ IDEA (recommended)

1. Open IntelliJ IDEA and choose **Open**, then select the `authmebia` folder.
2. IntelliJ will detect the Gradle project automatically and import it.
3. Wait for the Gradle sync to finish and dependencies to download.
4. Open the **Gradle** panel (right side) and run `Tasks > shadow > shadowJar`.
5. The output jar is in `out/artifacts/`.

### Command line

```bash
./gradlew shadowJar
```

The built jar is placed in `out/artifacts/`. Copy it to your server's `plugins/` folder alongside AuthMe Reloaded.

---

## Configuration

<details>
<summary>config.yml</summary>

```yaml
# AuthMeBia configuration.
# Text fields support MiniMessage color/decoration tags, e.g. <red>, <#ff0000>, <bold>.
# Use {player} as a placeholder for the player's name where supported.
# Use \n inside a string to insert a line break.

# Language code for messages (disconnect/kick, errors, chat).
# Built-in options: en (English), vi (Vietnamese), zh (Chinese Simplified), de (German), ru (Russian), fr (French).
# To add your own, copy plugins/AuthMeBia/lang/en.yml to lang/<code>.yml and edit it.
# Reload with /bia reload.
lang: en

# Anonymous usage statistics via bStats (restart required).
bstats: true

# Check new version of authmebia ;V
update_checker: true

# IPinfo settings for /bia look. The default free endpoint works without configuration.
look:
  ipinfo_url: "https://ipinfo.io/{ip}/json"
  ipinfo_token: ""

# Automatic authentication skip for already-verified identities.
# premium_autologin, bedrock_autologin and fastlogin default to false;
# session_autologin defaults to true.
auto:
  premium_autologin: false
  bedrock_autologin: false
  # link (default, safe) or geyser (unsafe unless Geyser's own online
  # auth-type is enabled -- see the full comment in config.yml)
  bedrock_mode: link
  # Skips the dialog for a player already authenticated by AuthMe's own
  # session feature. No effect unless AuthMe's settings.sessions.enabled
  # is also true. Default: true.
  session_autologin: true
  # Delegate premium/Bedrock verification to FastLogin or FastLoginPlus.
  # When true, premium_autologin and bedrock_autologin above are ignored.
  fastlogin: false

dialog:
  enabled: true
  menu: true
  min_protocol_version: 771
  # Deprecated / no effect. Kept so existing configs do not error.
  protocol_detect_wait_ms: 500
  button_width: 200
  # vertical (stacked) or horizontal (side by side)
  button_layout: vertical
  input_width: 200

  register:
    title: "<icons:trial_key> <#4287f5>Create Account</#4287f5>"
    content: "<gray>Welcome, {player}! Please create a password to register.</gray>"
    # On-screen title/subtitle while the player still has to register. Not part
    # of the dialog, so it also shows when dialog.enabled is false. Timing keys
    # live under dialog.notice below.
    notice:
      enabled: false
      title: "<#4287f5>Create an account to play</#4287f5>"
      subtitle: "<gray>Use the register screen to continue.</gray>"
    password_label: "Password"
    confirm_password_label: "Confirm Password"
    # Ask for an email during registration and store it as already verified.
    # Works even when email.enabled is false.
    email_add_nonverify: false
    submit_sound: ""
    # Post-join title sequence and the events allowed to play it.
    titles_scripts: ""
    titles_trigger: []

  login:
    title: "<icons:trial_key> <gold>Login</gold>"
    content: "<gold>Welcome back, {player}!</gold>"
    # On-screen title/subtitle while the player still has to log in. Same rules
    # as dialog.register.notice above.
    notice:
      enabled: false
      title: "<gold>Please log in</gold>"
      subtitle: "<gray>Use the login screen to continue.</gray>"
    password_label: "Password"
    submit_sound: ""
    # Post-join title sequence and the events allowed to play it.
    titles_scripts: ""
    titles_trigger: []

    forgot_password:
      # Self-service password reset via the email already on file.
      # Requires email.enabled or dialog.register.email_add_nonverify so an
      # email is stored on the account.
      enabled: false
      button: "<yellow>Forgot Password?</yellow>"
      button_sound: ""
      email_title: "<gold>Forgot Password</gold>"
      email_content: "<gray>Enter the email address registered to this account.</gray>"
      email_label: "Email"
      submit_button: "<green>Send Code</green>"
      submit_sound: ""
      invalid_email_error: "Incorrect email"
      no_email_message: "<red>No email is linked to this account. Please contact an admin.</red>"

  logout_button: "<red>Logout</red>"
  logout_sound: ""
  submit_register_button: "<green>Register</green>"
  submit_login_button: "<green>Login</green>"
  allow_close: true
  # Only used when allow_close is false; delay in ticks before re-checking
  # and re-showing an in-game dialog the player closed without a click.
  reopen_delay_ticks: 10

  # Timing shared by dialog.register.notice and dialog.login.notice.
  # stay_ticks: 0 keeps the notice on screen until login/register/logout.
  notice:
    fade_in_ticks: 10
    stay_ticks: 0
    fade_out_ticks: 10

  # Optional overrides applied only to Bedrock (Geyser/Floodgate) players.
  # Leave enabled: false to keep Bedrock identical to Java.
  bedrock:
    enabled: false
    button_width: 300
    input_width: 300
    # "" = inherit auth_mode.mode. Options: "", password, pin, slider
    auth_mode_override: ""

auth_mode:
  # password | pin | slider
  mode: password

  pin:
    length: 4
    title: "<gold>Enter your PIN</gold>"
    confirm_button: "<green>Confirm</green>"
    delete_button: "<red>⌫ Delete</red>"
    button_width: 100
    button_sound: ""

  slider:
    length: 4
    title: "<gold>Enter your code</gold>"
    confirm_button: "<green>Confirm</green>"
    button_width: 100
    button_sound: ""

rule:
  enabled: false
  title: "<gold>Server Rules</gold>"
  content: ""
  checkbox_label: "<yellow>I have read and agree to the rules</yellow>"
  agree_button: "<green>Agree</green>"
  agree_sound: ""

discord:
  enabled: false
  # Must be an https:// URL.
  webhook_url: ""
  # First registration in the player's current join session (normally their
  # first-ever join).
  register_first:
    enabled: true
    title: "Newbie :D"
    content: "**{player}** has registered. {player_avatar}"
  # Any other registration, e.g. after an unregister in the same session.
  register:
    enabled: true
    title: ""
    content: "**{player}** has registered. {player_avatar}"
  # MiniMessage works in title/content (converted to Discord markdown);
  # {player} and {player_avatar} are replaced. The avatar is uploaded with the
  # message, so no external avatar service is needed. The player profile must
  # contain a skin texture; without one (offline-mode servers usually need a
  # skin plugin) the message is sent without a thumbnail.

welcome_image:
  enabled: false

links:
  enabled: false
  position: grouped
  button_width: 200
  buttons:
    - enabled: true
      label: "<#5865F2>Discord</#5865F2>"
      action: open_url
      value: "https://discord.gg/abc"
      width: 200
      # position: top
    - enabled: true
      label: "<gray>{player}, copy IP</gray>"
      action: copy
      value: "play.example.com"
      width: 200
      # position: bottom

captcha:
  enabled: false
  length: 5
  title: "<gold>Verification</gold>"
  content: "<gray>Type the code below to continue:</gray>\n<white><bold>{code}</bold></white>"
  input_label: "Enter code"
  submit_button: "<green>Verify</green>"
  submit_sound: ""
  trust_duration_seconds: 18000

attempts:
  # Upgrading from an older config.yml? login_attempts, otp_attempts and
  # email_attempts were merged into this block. The old keys are still read
  # when the new path is missing, so existing values survive; once a key is
  # edited through /bia settings the new path exists and wins.
  login:
    enabled: true
    max_tries: 5
  otp:
    enabled: true
    max_tries: 5
  email:
    max_tries: 5
    ban_after_offenses: 3
    ban_durations_seconds: [1800, 7200, 43200, 172800]
    offense_reset_minutes: 60

login_timeout:
  enabled: true
  seconds: 60
  kick_message: "<red>Authentication timed out. Please reconnect.</red>"

recover:
  # How long (in minutes) a /bia recover flag stays armed. 0 disables the
  # expiry; flags written by an older version without a timestamp count as
  # expired. Valid range: 0-10080.
  flag_ttl_minutes: 15
  title: "<gold>Reset Password</gold>"
  content: "<gray>An admin has requested you set a new password.</gray>"
  new_password_label: "New password"
  confirm_password_label: "Confirm password"
  submit_button: "<green>Set Password</green>"
  submit_sound: ""
  # Post-join title sequence and the events allowed to play it.
  titles_scripts: ""
  titles_trigger: []
  success_message: "<green>Password updated successfully.</green>"
  mismatch_message: "<red>Passwords do not match. Try again.</red>"

# Password-set dialog shown once, the first time a player joins via
# auto.premium_autologin or auto.bedrock_autologin. Has no effect if both
# of those are false, and no effect while auto.fastlogin is on: AuthMeBia
# does not register the premium account itself in that mode, so there is no
# placeholder password to replace.
premium:
  # Master switch for the password-set dialog on first auto-login.
  # When false, auto-logged-in players will not be prompted to set a custom
  # password, keeping the internally generated placeholder password.
  # Default: true. Note: this does not affect AuthMe's
  # settings.restrictions.maxRegPerIp check, which is enforced separately
  # before any dialog registration.
  enabled: true
  title: "<gold>Set Your Password</gold>"
  content: "<gray>You were signed in automatically. Please set a password for your account (used if you ever join from a non-verified client).</gray>"
  new_password_label: "New password"
  confirm_password_label: "Confirm password"
  submit_button: "<green>Set Password</green>"
  submit_sound: ""
  success_message: "<green>Password set successfully.</green>"
  mismatch_message: "<red>Passwords do not match. Try again.</red>"

email:
  # For email capture during registration without verification, see
  # dialog.register.email_add_nonverify above.
  enabled: false
  # Replace AuthMe's chat-based /unreg code with a dialog.
  unregister_verify: true
  code_length: 6
  resend_cooldown: 60
  field_label: "Email"
  verify_title: "<gold>Verify your email</gold>"
  verify_content: "<gray>A code was sent to {email}.\nResend available in {cooldown}s.</gray>"
  code_label: "Code"
  verify_button: "<green>Verify</green>"
  verify_sound: ""
  resend_button: "<yellow>Resend code</yellow>"
  resend_sound: ""
  resend_button_cooldown: "<gray>Resend ({cooldown}s)</gray>"
  cancel_button: "<gray>Cancel</gray>"
  invalid_email_message: "<red>Please enter a valid email address.</red>"
  send_failed_message: "<red>Could not send the email. Please contact an admin.</red>"
  wrong_code_error: "Incorrect code"

totp_2fa:
  # Shows a 2FA dialog after login if the player has TOTP enabled in AuthMe.
  # Requires AuthMe 5.6+.
  enabled: false
  title: "<gold>Two-Factor Authentication</gold>"
  content: "<gray>Enter your 6-digit authenticator app code:</gray>"
  input_label: "Authenticator code"
  submit_button: "<green>Verify</green>"
  submit_sound: ""
  wrong_code_error: "Invalid code"

# Named title/actionbar entries referenced as <titles:name>. Each entry
# supports title, subtitle, actionbar, and delay (seconds, 0.1-60).
# Preview one in-game with: /bia titles <title> <player> show [seconds]
custom_titles:
  hello:
    title: "<gold>Hello, {player}!</gold>"
    subtitle: "<gray>Welcome to the server.</gray>"
    actionbar: ""
    delay: 3
  welcome:
    title: "<gradient:gold:yellow>Welcome!</gradient>"
    subtitle: "<white>Have fun and play fair.</white>"
    actionbar: "<yellow>Read /rules before playing.</yellow>"
    delay: 3

# Custom dialog screens. Show with: /bia screen <id> [player]
# Reset a player's "closed forever" checkbox: /bia screen reset <player> [id]
# Button actions: close, open_url, copy, command, console,
#                 <custom_screen:ID>, <custom_menu:ID>
# Buttons also accept position: top | bottom | <number> | row:col
# See the "Linking dialogs and moving buttons" section above for examples.
custom_screens:
  - id: example
    enabled: false
    title: "<icons:trial_key> <gold>Server Notice</gold>"
    content: "<gray>Welcome to the server, <yellow>{player}</yellow>!\nHave fun playing.</gray>"
    allow_close: true
    button_width: 200
    # command (default), postjoin, or prejoin -- see doc/README.md
    trigger: postjoin
    sound_on_show: ""
    # Optional title sequence for this screen (post-join only).
    titles_scripts: ""
    titles_trigger: []
    # Optional agreement checkbox -- see doc/README.md for checkbox_action
    checkbox_label: "<gray>Don't show this again</gray>"
    checkbox_action: close
    buttons:
      - label: "<green>OK</green>"
        action: close
        sound: "minecraft:ui.button.click"
      - label: "<#5865F2>Discord</#5865F2>"
        action: open_url
        value: "https://discord.gg/abc"
        width: 200

# Custom menus: dialogs registered into the vanilla pause screen and/or the
# Quick Actions menu. Unlike custom_screens these are registered at server
# startup, so a restart is required after editing (no /bia reload), and their
# own title/content take no placeholders or <icons:name>. Button actions:
# close, open_url, copy, command, or <custom_screen:ID>/<custom_menu:ID>
# (resolved on click, so a screen opened this way does get {player}).
# Buttons accept position: top | bottom | <number> | row:col.
# Full field notes live in config.yml above the section.
custom_menus:
  - id: server_menu
    enabled: false
    # pause (default), quick_actions, or both
    target: pause
    title: "<gold>Server Menu</gold>"
    external_title: "<gold>Server Menu</gold>"
    content: "<gray>Pick an option below.</gray>"
    allow_close: true
    button_width: 200
    buttons:
      - label: "<green>Close</green>"
        action: close
      - label: "<#5865F2>Discord</#5865F2>"
        action: open_url
        value: "https://discord.gg/abc"
      - label: "<aqua>Server rules</aqua>"
        action: command
        value: "/rules"

ip_ban:
  enabled: false
  threshold: 10
  ban_durations_seconds: [600, 1800, 3600, 86400]

# Named icons usable inline anywhere via <icons:name> (titles, content,
# button labels, custom screen text, etc.) -- see doc/README.md for the
# full sprite/player_head/item field reference.
custom_icons:
  trial_key:
    type: sprite
    atlas: items
    sprite: item/trial_key
  settings_general:
    type: sprite
    atlas: items
    sprite: item/comparator
  settings_auto:
    type: sprite
    atlas: items
    sprite: item/clock
  settings_security:
    type: sprite
    atlas: items
    sprite: item/iron_door
  settings_appearance:
    type: sprite
    atlas: items
    sprite: item/painting
  settings_auth:
    type: sprite
    atlas: items
    sprite: item/name_tag
  config_section:
    type: sprite
    atlas: items
    sprite: item/writable_book
  ui_save:
    type: sprite
    atlas: items
    sprite: item/lime_dye
  ui_back:
    type: sprite
    atlas: items
    sprite: item/arrow
  ui_exit:
    type: sprite
    atlas: items
    sprite: item/barrier

config_version: 7
```

</details>

<details>
<summary>notifications.toasts and integrations</summary>

```yaml
# Custom notifications shown once per player per check.
notifications:
  toasts:
    - name: welcome_toast
      check: first_register
      title: "<gold>Welcome!</gold>"
      content: "<gray>Thanks for joining the server.</gray>"
      icon: "minecraft:player_head"
      sound: "minecraft:entity.player.levelup 0.6 1.0"
      delay: 5
      frame: task

# Optional integrations with third-party item/resource-pack plugins.
# Each self-checks whether the target plugin is installed; if not, it does
# nothing and never affects login/registration.
integrations:
  itemsadder:
    enabled: false
  nexomc:
    enabled: false
  oraxen:
    enabled: false
```

</details>

---
## contributors

<a href="https://github.com/mytai20100/authmebia/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=mytai20100/authmebia" />
</a>