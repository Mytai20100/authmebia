# AuthMeBia — Documentation

---

## MiniMessage Formatting

[MiniMessage](https://docs.advntr.dev/minimessage/format.html) formatting:

| Tag example | Effect |
|---|---|
| `<red>`, `<gold>`, `<#4287f5>` | Colors |
| `<bold>`, `<italic>`, `<underlined>` | Decorations |
| `<gradient:red:blue>text</gradient>` | Gradient |
| `<rainbow>text</rainbow>` | Rainbow |
| `<font:minecraft:alt>text</font>` | Custom font |
| `<hover:show_text:'tip'>text</hover>` | Hover tooltip |
| `<click:open_url:'https://...'>text</click>` | Click action |
| `<key:jump>` | Keybind display |

Use `{player}` anywhere as a placeholder for the player's name.
Use `\n` inside any string to insert a line break.

### Message categories

Each language file has three sections:

**`disconnect`** — shown on the disconnect / kick screen.

| Key | When shown |
|-----|------------|
| `verification_failed` | Captcha not solved |
| `registration_cancelled` | Player closed the register dialog |
| `must_agree_rules` | Player declined the rules checkbox |
| `login_failed` | Player exceeded wrong-password attempts (pre-spawn) |
| `logout` | Player clicked the Logout button |
| `too_many_attempts` | Per-session attempt limit hit (in-game dialog) |
| `ip_banned` | IP temporarily banned after crossing the `ip_ban.threshold` |

**`error`** — inline labels appended to the dialog input field on failure.

| Key | When shown |
|-----|------------|
| `wrong_password` | Password does not match |
| `password_empty` | Submitted an empty password |
| `passwords_mismatch` | Register confirm field does not match |
| `captcha_incorrect` | Wrong captcha code |

**`message`** — in-game chat messages sent to the player after they have spawned
(only used when `dialog.menu` is `false`, i.e. the in-game / post-spawn dialog path).

| Key | When shown |
|-----|------------|
| `wrong_password` | Wrong password in the in-game login dialog |
| `password_empty_or_mismatch` | Empty or mismatched password in the in-game register dialog |

### Placeholders

All message values support:

| Placeholder | Replaced with |
|-------------|--------------|
| `{player}` | The player's username |
| `{player_ip}` | The player's IP address |

### Adding a custom language

1. Copy `lang/en.yml` to `lang/<code>.yml` (e.g. `lang/fr.yml`).
2. Translate the values.
3. Set `lang: fr` in `config.yml`.
4. Run `/bia reload`.

---

## Registration Email Without Verification

Set `dialog.register.email_add_nonverify: true` to ask for an email on the
password registration form. After registration succeeds, the address is stored
directly on the AuthMe account and treated as verified: no code is sent and no
verify dialog is shown.

This is useful when you want an email on file for password recovery without
enabling the full verification flow. It requires AuthMe email/datasource support;
if that is unavailable, the field is hidden and a warning is logged at startup.

- Works even when `email.enabled` is false.
- Takes precedence over `email.enabled: true` when both are enabled.
- Only applies to `auth_mode: password`; PIN/slider modes have no text field.
- The email field is required and uses the same validation as normal
  registration email verification.
- AuthMe's SMTP settings must still be configured for players to use
  "Forgot Password?", since reset codes are sent through AuthMe.

---

## Email Verification And Session State

When a player really verifies a code during registration (`email.enabled: true`),
the address is stored on the AuthMe account and the player is also marked as
verified in AuthMe's own `VerificationCodeManager` — the same state `/email code`
sets. As a result `/unreg`, `/changepassword` and `/email` do not ask for a
second code in the same session.

The same applies to the in-game (post-spawn) register dialog, and to the case
where registration finishes through `forceLogin` because AuthMe's `LoginEvent`
did not arrive in time. The address is persisted once, in both paths.

AuthMe clears this state on quit, so the next session starts unverified again,
exactly like AuthMe's own behaviour.

---

## Password Recovery ("Forgot Password?")

In addition to admin-forced recovery (`/bia recover`), players can reset their
own password from the login dialog itself, without any admin involvement.

### Requirements

- `dialog.login.forgot_password.enabled: true` in `config.yml`.
- The account must already have an email on file. This can happen in two ways:
  - `email.enabled: true`, where the player verifies a code during
    registration; or
  - `dialog.register.email_add_nonverify: true`, where the player enters an
    email during registration and it is stored as already verified without a
    code. This works even when `email.enabled` is false.

  Accounts registered before either option was enabled, or that skipped the
  email field, have no email on file.
- AuthMe's own SMTP settings (`Email.mailAccount`, `Email.mailPassword`,
  `Email.mailSMTP`) must be configured, since the reset code is sent through
  the same `EmailService` used by registration email verification.

### Flow

1. On the login dialog, the player clicks **Forgot Password?** (label set by
   `dialog.login.forgot_password.button`).
2. If the account has no email , the player sees a message telling
   them to contact an admin (`no_email_message`) and the flow stops there —
   nothing is sent.
3. Otherwise, the player is asked to enter the email address registered to
   the account (`email_title` / `email_content` / `email_label`). This is a
   confirmation step, not a lookup — the address must match what AuthMe has
   stored, or the player sees `invalid_email_error`.
4. Once confirmed, a numeric code (length `email.code_length`) is emailed to
   that address, and the player sees the same verify dialog used for
   registration email verification, including the resend cooldown
   (`email.resend_cooldown`).
5. After the code is verified, the player is shown the same two-field reset
   dialog used by admin-forced recovery (`recover.*` in `config.yml`) to set
   a new password.

### Relevant config keys

All keys below live under `dialog.login.forgot_password` in `config.yml`
unless noted otherwise:

| Key | Description |
|-----|-------------|
| `enabled` | Master switch for the button and the whole flow |
| `button` / `button_sound` | Label and click sound for the Forgot Password button |
| `email_title` | Title reused for both the email-entry step and the "no email on file" notice |
| `email_content` | Body text of the email-entry step |
| `email_label` | Label of the email input field |
| `submit_button` / `submit_sound` | Label and click sound for the button that submits the entered email |
| `invalid_email_error` | Inline error when the entered email doesn't match the one on file |
| `no_email_message` | Shown instead of the email field when the account has no email on file |

The code-length, resend cooldown, and wrong-code error reuse the existing
`email.code_length`, `email.resend_cooldown`, and `email.wrong_code_error`
settings, since this step is the same verify dialog used during registration.

---

## Unregister Verification

AuthMe protects `/unreg` (and `/unregister`) with an email verification code
when the account has an email on file. By default AuthMe sends that code in
chat and asks the player to type `/email code <code>` before the command runs.
AuthMeBia can replace that chat step with a dialog:

```yaml
email:
  # Works even when email.enabled is false, as long as AuthMe's own
  # Email.mailAccount / Email.mailPassword / Email.mailSMTP are configured.
  unregister_verify: true
```

### Flow

1. The player runs `/unreg <password>` or `/unregister <password>`.
2. If AuthMe would require a verification code, AuthMeBia cancels the command
   and checks the password itself with `AuthMeApi#checkPassword` (on the async
   scheduler, so bcrypt/argon never runs on the server thread). A wrong
   password is reported with `message.wrong_password` and no code is sent.
   AuthMe's own `/unreg` mails the code *before* it reaches its password check,
   so this ordering is deliberate: without it a wrong password would still
   consume an email and the dialog could no longer tell the player why.
3. When the password is correct the verify dialog is shown first, and only then
   is the numeric code mailed to the account's stored email. If the client
   cannot render dialogs, or the mail cannot be sent, the form is closed and
   `email.send_failed_message` is shown, so no code is left in the inbox that
   the player has no way to enter.
4. The player enters the code. Resend uses `email.resend_cooldown`, and the
   wrong-code/attempt limits use `email.wrong_code_error`, `attempts.*`
   and the IP guard.
5. After the code is correct, AuthMeBia marks the session as verified and
   removes the account with `forceUnregister`. The original command is never
   replayed, so the password does not travel the command pipeline (listeners,
   command logs, social-spy) and AuthMe does not ask for a second code.

The Cancel button uses `email.cancel_button`. The dialog is skipped for
players without an email, players without AuthMe's verification permission,
players on clients that cannot render dialogs, and when
`email.unregister_verify: false`.

---

## Button Layout

`dialog.button_layout` controls how the main action buttons are arranged
inside the register and login dialogs:

| Value | Behaviour |
|-------|-----------|
| `vertical` (default) | Buttons are stacked one per row |
| `horizontal` | Buttons are placed side by side in a single row |

This applies consistently to every main button in both dialogs — Login,
Forgot Password, and Logout in the login dialog; Register and Logout in the
register dialog — plus any link buttons shown alongside them when
`links.position` is not `separated`. Custom screens and other standalone
dialogs (captcha, 2FA, recover, rule) are unaffected and keep their own
layout.

### Individual `position`

Every `links.buttons` entry (and every button of a custom screen or menu)
accepts an optional `position` key that overrides where it ends up:

| Value | Behaviour |
|-------|-----------|
| `top` | Placed above the main button cluster (Login/Register/Logout) |
| `bottom` | Placed below everything |
| `1`, `2`, ... | That slot in the final list, counted from the top |
| `row:col` | An exact cell of the button grid, both 1-based (`2:1`, `2,2`, `r2c1`). The dialog widens to the widest column used, so `2:1` + `2:2` sit side by side |
| `footer` | `links.buttons` only: the dialog's separate exit row (the slot Logout uses with `links.position: separated`); also `separate` / `exit`. Only the first footer button gets it, the rest fall back to `bottom`. On a custom screen or menu it simply means `bottom` |

Entries without `position` keep the layout chosen by `links.position` and the
order they appear in the config, so existing configs are unchanged. An
unparsable value is ignored rather than treated as an error. With
`links.position: separated` the link buttons already render in their own
group, so individual `position` values have no effect there.

A `row:col` cell is applied to the list built so far, so numbers and grid
cells can be mixed; a cell past the current end lands in the last slot
(a dialog grid cannot have gaps).

---

## Button Click Sounds

Nearly every clickable button across AuthMeBia's dialogs supports an optional
click sound, configured with a `*_sound` key next to that button's label.
Examples: `dialog.register.submit_sound`, `dialog.login.submit_sound`,
`dialog.logout_sound`, `rule.agree_sound`, `captcha.submit_sound`,
`email.verify_sound`, `email.resend_sound`, `totp_2fa.submit_sound`,
`recover.submit_sound`, `auth_mode.pin.button_sound`,
`auth_mode.slider.button_sound`, and `dialog.login.forgot_password.button_sound`
/ `submit_sound`. Custom screens configure sounds per-screen and per-button
instead (`sound_on_show` and `sound`, see the Custom Screens section below).

Leave a `*_sound` key as `""` (the default) to play no sound.

### Sound format

```
"namespace:sound.name"
"namespace:sound.name volume pitch"
```

Examples:
- `"minecraft:ui.button.click"`
- `"minecraft:ui.button.click 1.0 1.0"`

Sounds only play in the in-game (post-spawn) path — the same restriction as
custom screen sounds. They have no effect during the pre-spawn blocking
phase, since that phase runs before the player has a client-side audio
context tied to a spawned entity.

---

## Auto-Login And FastLogin Delegation

`auto` controls which connections skip the register/login dialog because their
identity was verified some other way.

| Key | Default | Effect |
|-----|---------|--------|
| `session_autologin` | `true` | Skips the dialog when AuthMe's own session feature would accept the connection |
| `premium_autologin` | `false` | Skips the dialog when the connecting premium UUID matches the one stored on the account |
| `bedrock_autologin` | `false` | Skips the dialog for Bedrock players; `bedrock_mode` picks how far that trust goes (`link` or `geyser`) |
| `fastlogin` | `false` | Delegates premium and Bedrock verification to FastLogin or FastLoginPlus |

### FastLogin / FastLoginPlus delegation

If you would rather trust a dedicated, widely audited plugin for premium and
Bedrock verification, install
[FastLogin](https://github.com/games647/FastLogin) (or its fork
[FastLoginPlus](https://github.com/Hayston1001/FastLoginPlus)) and set:

```yaml
auto:
  fastlogin: true
```

With that on:

- `premium_autologin`, `bedrock_autologin` and `bedrock_mode` are ignored, so
  the two paths can never disagree and nothing is verified twice.
- AuthMeBia shows no pre-join dialog at all. FastLogin can only act after the
  player has joined (it calls AuthMe's `forceLogin`), so a pre-join dialog
  would block every premium/Bedrock player before they could be verified.
- After join, AuthMeBia waits about two seconds for AuthMe to report a login.
  If one arrives the dialog is skipped; if not (cracked player, FastLogin not
  verifying this connection, or AuthMe refusing the login) the normal
  post-join dialog is shown.
- If neither plugin is installed the flag does nothing and a warning is logged
  at startup, so a mistyped plugin name cannot silently turn auto-login off.

AuthMeBia never calls into FastLogin directly: it only checks that one of the
two plugins is enabled and then lets AuthMe's own login event drive the
decision.

---

## Brute-Force Protection

Three independent settings protect against repeated wrong-password and
wrong-code attempts. They all live under `attempts`; `attempts.login` and
`attempts.otp` are enabled by default, `ip_ban` is opt-in (disabled by
default).

> Upgrading: `login_attempts`, `otp_attempts` and `email_attempts` were merged
> into `attempts`. An existing `config.yml` is not rewritten, and `Cfg` still
> reads the old keys when the new path is absent, so a server keeps its current
> values. Once you edit a key through `/bia settings` (or regenerate the file)
> the new path exists and wins; the stale old block can then be deleted.

### Login attempt limit (`attempts.login`)

Kicks the player after too many wrong passwords within a single login dialog
session (the counter resets on each new connection). Enabled by default.

| Key | Description |
|-----|-------------|
| `enabled` | Master switch. Default: `true` |
| `max_tries` | Number of wrong attempts allowed before a kick (minimum 1) |

The kick uses the `disconnect.too_many_attempts` message from the active
language file.

### OTP / 2FA attempt limit (`attempts.otp`)

Same idea as `attempts.login`, but for one-time codes: the 2FA (TOTP) prompt
shown after a correct password, the forgot-password email code, and the
registration email code. Kicks the player after too many wrong codes within
that session. Enabled by default.

| Key | Description |
|-----|-------------|
| `enabled` | Master switch. Default: `true` |
| `max_tries` | Number of wrong code attempts allowed before a kick (minimum 1) |

Uses the same `disconnect.too_many_attempts` message as `attempts.login`.

### Email code escalation (`attempts.email`)

The per-session limit for email codes is `attempts.email.max_tries`; the
other keys decide what happens once that limit is exhausted.

| Key | Description |
|-----|-------------|
| `max_tries` | Wrong codes allowed in one code dialog (1-20). Default: `5` |
| `ban_after_offenses` | Exhausted sessions forgiven before an IP ban. Default: `3`, `0` disables |
| `ban_durations_seconds` | Escalating ban durations. Default: `[1800, 7200, 43200, 172800]` |
| `offense_reset_minutes` | How long an offense is remembered (1-10080). Default: `60` |

### IP ban (`ip_ban`)

Tracks wrong-password and wrong-OTP/2FA-code attempts per IP address across
sessions (not just one dialog), and issues a temporary Bukkit IP ban once
the threshold is crossed. Repeated offenses from the same IP escalate to
longer ban durations.

| Key | Description |
|-----|-------------|
| `enabled` | Master switch |
| `threshold` | Wrong attempts from the same IP before the first ban (minimum 1) |
| `ban_durations_seconds` | List of ban lengths in seconds, one per escalation level; the last value repeats for any further offense |

The default escalation is `[600, 1800, 3600, 86400]` — 10 minutes, 30
minutes, 1 hour, then 1 day for every offense after that. The ban reason
shown to the player uses the `disconnect.ip_banned` message, with
`{player_ip}` filled in.

All counters are tracked in memory and reset when the plugin restarts.

---

## Custom Icons (`<icons:name>`)

Any MiniMessage string anywhere in `config.yml` (dialog titles, content,
button labels, custom screen text, etc.) can show a small inline icon by
placing the tag `<icons:name>` wherever you want it to appear — the tag is
replaced in place, so position in the string is entirely up to you:

```yaml
title: "<icons:trial_key> <gold>Login</gold>"
title: "<gold>Login</gold> <icons:trial_key>"
content: "Welcome!\n<icons:trial_key> Read the rules below."
```

Each icon is defined once under `custom_icons:` in `config.yml`, keyed by the
name used after `icons:` in the tag:

```yaml
custom_icons:
  trial_key:
    type: sprite
    atlas: items
    sprite: item/trial_key
```

### Icon types

| `type` | Description | Fields |
|--------|-------------|--------|
| `sprite` | An icon from a texture atlas — the same kind of icon vanilla uses for items/effects in its own UI. | `atlas` (default `items`), `sprite` (e.g. `item/trial_key`) |
| `player_head` | A player's head. | `player` (default `{player}`, the viewing player) |
| `item` | A full item icon, including custom model data/enchant glow via the item itself. | `material` (a Bukkit `Material` name), `show_decorations` (default `true`), `show_tooltip` (default `true`), `width`/`height` (default `16`) |

Only `sprite` and `player_head` icons can be placed inline via
`<icons:name>` — an `item` icon has no inline text form, so `<icons:name>`
for an `item`-type entry resolves to nothing wherever it's placed. `item`
icons are only usable through a custom screen's `icon:` field instead (see
Custom Screens below), which shows them as a small icon above the dialog's
content.

Anything invalid or missing — an unknown name, a bad sprite/material, etc. —
is silently treated as "no icon", so a bad tag or a bad entry never breaks
the surrounding text or the dialog itself.

---

## Custom Titles (`<titles:name>`)

`custom_titles:` (below `custom_icons:`) defines named title/actionbar
entries. Each entry can set `title`, `subtitle`, `actionbar`, and `delay`
(seconds). `{player}` and the usual MiniMessage tags, including
`<icons:name>`, work in all three text fields.

```yaml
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
```

### Previewing custom titles (`/bia titles`)

Preview a single entry in-game without changing `config.yml`:

```
/bia titles <title> <player> show [seconds]
/bia titles welcome mytai show 1
```

The target player must be online. `[seconds]` overrides that entry's `delay`
for the preview only (0.1-60); without it, the configured delay is used.
Previewing cancels any title sequence currently playing for that player, so
the requested title appears immediately. Requires `authmebia.titles`
(default: OP).

A sequence is a string or list of `<titles:name>` references. Entries play
in order; each entry stays visible for its own `delay` before the next one
starts:

```yaml
titles_scripts: "<titles:hello> <titles:welcome>"
# or:
titles_scripts:
  - "<titles:hello>"
  - "<titles:welcome>"
```

`titles_scripts` and `titles_trigger` are supported in
`dialog.login`, `dialog.register`, `recover`, and each `custom_screens`
entry. `titles_trigger` accepts one event name or a list:

| Trigger | When it fires |
|---------|---------------|
| `is_registed` | The player successfully registers (including via AuthMe's own command) |
| `is_login` | The player successfully logs in |
| `is_recover` | A flagged password reset completed successfully |
| `is_logout` | The player logs out while still connected; the login dialog is re-shown. Only `dialog.login`, `dialog.register`, and `recover` receive this trigger; custom screens are not shown on logout. |
| `is_rejoin` | A returning player successfully logs in |
| `is_firstjoin` | The player's first join successfully authenticates |

An empty/omitted `titles_trigger` uses the section's default event:
`is_registed` for `dialog.register`, `is_login` for `dialog.login`, and
`is_recover` for `recover`. For a custom screen, an empty/omitted trigger means the script
plays whenever that screen is shown post-join. `is_logout` is not available
for custom screens because they are not shown on logout; put logout titles in
`dialog.login` instead. Titles are only played after the player has joined the
server; pre-join dialogs never play them because the client is still in the
configuration phase.

---

## Custom Screens

AuthMeBia includes a mini-framework for defining fully custom dialog screens that
admins can show to players on demand or automatically on join.

### Defining a screen

Add entries to `custom_screens` in `config.yml`:

```yaml
custom_screens:
  - id: welcome
    enabled: true
    title: "<gradient:gold:yellow>Welcome!</gradient>"
    content: "<gray>Hello, <white>{player}</white>!\nEnjoy your stay.</gray>"
    allow_close: true
    button_width: 200
    trigger: postjoin
    sound_on_show: "minecraft:entity.player.levelup 0.5 1.2"
    buttons:
      - label: "<green>Play!</green>"
        action: close
        sound: "minecraft:ui.button.click"
      - label: "<aqua>Rules</aqua>"
        action: command
        value: "/rules"
      - label: "<#5865F2>Discord</#5865F2>"
        action: open_url
        value: "https://discord.gg/abc"
```

### Screen fields

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `id` | string | required | Unique ID used with `/bia screen <id>` |
| `enabled` | boolean | `true` | Enable/disable without removing the entry |
| `title` | string | `"Notice"` | Dialog title. Full MiniMessage, can include `<icons:name>` (see Custom Icons below). |
| `content` | string | `""` | Dialog body. Full MiniMessage + `\n`. |
| `allow_close` | boolean | `true` | Whether ESC/click-outside closes the dialog |
| `button_width` | int | `dialog.button_width` | Default width for buttons in this screen |
| `trigger` | string | `command` | When the screen auto-shows (see below) |
| `sound_on_show` | string | `""` | Sound played when the screen opens (in-game only) |
| `titles_scripts` | string/list | none | Optional `<titles:name>` sequence shown with this screen. Ignored for `trigger: prejoin`. |
| `titles_trigger` | string/list | none | Post-join event(s) that allow `titles_scripts` to play. `is_logout` is dialog-only; see Custom Titles above. |
| `icon` | string | none | Name of an `item`-type entry under `custom_icons:` in `config.yml`, shown as a small icon above the dialog's content. Only `item`-type icons are usable here — `sprite`/`player_head` icons go inline in `title`/`content` instead, via `<icons:name>`. |
| `checkbox_label` | string | none | If set, shows a checkbox with this label (MiniMessage + `{player}`). Leave unset for no checkbox. |
| `checkbox_action` | string | `show` | What ticking `checkbox_label` does when the player dismisses the screen — see below. Only takes effect for `postjoin`/`prejoin` triggers; `/bia screen <id>` and a `<custom_screen:ID>` button always show the screen regardless, since those are explicit. |

### `checkbox_action` values

| Value | Behaviour |
|-------|-----------|
| `show` (default) | Purely cosmetic — the screen shows again next time it's triggered either way. |
| `close` | Ticked = never show this screen to this player again (persisted, survives restarts). Left unticked = shows again next time, same as `show`. |

`checkbox_action: close` only fires from a `close`, `command`, `console`, or
`<custom_screen:ID>` button — `open_url` and `copy` are client-only actions
that never send the checkbox's value back to the server, so a checkbox on a
screen with only those button types can never actually trigger it. Use `/bia
screen reset <player> [id]` to clear a player's "closed forever" checkbox for
a screen (omit `id` to reset all screens for that player).


### `trigger` values

| Value | Behaviour |
|-------|-----------|
| `command` | Only shown via `/bia screen <id> [player]` (default) |
| `postjoin` | Queued after the player authenticates and spawns |
| `prejoin` | Shown during the pre-spawn phase (blocking), after auth, before spawn, in config order |

When `trigger: postjoin` or `trigger: prejoin`, the screen is shown on **every
login or registration** while `enabled: true`. Set `enabled: false` when you
no longer want it auto-shown.

### Screen sequences

All screens with the same trigger are processed in the order they appear in
`custom_screens`, from top to bottom. Disabled screens and screens suppressed
by `checkbox_action: close` are skipped, but they keep their position in the
list.

- `prejoin`: every eligible screen runs one at a time during the pre-spawn
  phase. The next screen starts only after the current screen receives a
  button click (a 30-second safety timeout advances the sequence if the client
  never responds), and the player cannot spawn until the sequence finishes.
- `postjoin`: every eligible screen is queued after authentication and spawn.
  The next screen opens after the current screen receives a button click, so
  multiple postjoin screens no longer replace each other or get skipped.

The queue advances only on a server-side button action: `close`, `command`,
`console`, or a `<custom_screen:ID>` button. `open_url` and `copy` are handled
entirely by the client and do not notify the server, and closing with ESC or
by clicking outside the dialog does not advance the queue either. If a screen
has no server-side button, AuthMeBia adds a fallback `OK` button so the dialog
can be closed and the next screen can still be reached. Manual `/bia screen
<id>` calls are immediate and do not use the automatic queue.

A `<custom_screen:ID>` button opens that screen and hands the rest of the
sequence to it, so the chain ends where a single screen would and the queue
never advances twice. During `prejoin` the nested screen runs inside the same
blocking step, so the player still cannot spawn while it is on screen.

### Button fields

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `label` | string | `"OK"` | Button text. Full MiniMessage + `{player}`. |
| `action` | string | `close` | What happens when clicked (see below) |
| `value` | string | `""` | URL, text, or command. Supports `{player}`. |
| `width` | int | `button_width` | Button width in pixels |
| `sound` | string | `""` | Sound played on click (in-game only) |
| `position` | string/int | config order | Where the button sits in this screen's button list: `top`, `bottom`, a 1-based number, or `row:col` for a grid cell. |

`position` only changes the order of the buttons inside that dialog; the
`action`/`value` pair is unaffected. A value that is not one of the accepted
forms is ignored, so the button keeps its configured place. The same field
works on `custom_menus` buttons.

### Button `action` values

| Value | Behaviour |
|-------|-----------|
| `close` | Closes the dialog |
| `open_url` | Opens `value` as a URL in the player's browser |
| `copy` | Copies `value` to the player's clipboard |
| `command` | Runs `value` as a command dispatched by the player |
| `console` | Runs `value` as a command dispatched by the console |
| `<custom_screen:ID>` | Opens another `custom_screens` entry, replacing this dialog |
| `<custom_menu:ID>` | Opens a `custom_menus` entry (see Dialog Links below) |

A tag target can also be written as `action: open_screen` (or `open_menu`)
with the id in `value:` if you prefer that style; both forms are equivalent.

### Dialog links (`<custom_screen:ID>` / `<custom_menu:ID>`)

```yaml
buttons:
  - label: "<aqua>Rules</aqua>"
    action: "<custom_screen:rules>"
  - label: "<gold>Server Menu</gold>"
    action: "<custom_menu:server_menu>"
```

Both tags are resolved when the dialog is built (for a `custom_screens` entry)
or when its button is clicked (for a `custom_menus` entry):

- An id that does not exist, or that points at a disabled screen, drops that
  single button and logs one console warning. The rest of the dialog is
  unaffected and clicking can never fail.
- A button that opens its own screen is dropped too, so a screen cannot be
  made to open itself in a loop.
- The warnings are emitted at startup and on `/bia reload`, so a broken
  reference is visible without waiting for a player to join.
- Clicking a `<custom_screen:ID>` button always shows that screen, even if the
  player has ticked a `checkbox_action: close` checkbox on it earlier. The
  checkbox only suppresses the automatic `postjoin`/`prejoin` show.

Both tags work in `custom_screens` buttons and in `custom_menus` buttons. A
menu resolves its target at click time, so a screen it opens is read from the
current `config.yml` (a `/bia reload` edit is picked up) and resolves
`{player}` and PlaceholderAPI normally.

Three limits come from how `custom_menus` work:

- A menu is registered once at startup, so a tag can only point at a menu that
  was already in `config.yml` when the server started. Adding one and running
  `/bia reload` logs a warning naming that entry until the next restart.
- A menu's own title, `external_title` and content are fixed before any player
  exists, so they have no `{player}`, no PlaceholderAPI and no `<icons:name>`.
- A menu dialog reports no dismissal back to the server, so a
  `<custom_menu:ID>` button is dropped on a `prejoin` screen and on a screen
  that is part of a `postjoin` sequence, because the remaining screens would
  never be reached. Put such a button on a screen that is shown on its own, or
  use a `<custom_screen:ID>` button instead.

Navigating between screens replaces the current dialog; there is no history.
ESC closes the whole dialog, so if you want a "Back" button, add one
explicitly:

```yaml
  - label: "<gray>Back</gray>"
    action: "<custom_screen:main_menu>"
```

During `prejoin` a chain of screens still runs inside the same blocking step:
each screen is shown, awaited and replaced in turn, so the pre-join queue
cannot advance while a nested screen is on screen. The chain is capped at 8
screens; a longer one is stopped with a console warning.

### Sound format

Both `sound_on_show` (per screen) and `sound` (per button) use the same format:

```
"namespace:sound.name"
"namespace:sound.name volume pitch"
```

Examples:
- `"minecraft:ui.button.click"`
- `"minecraft:entity.player.levelup 0.5 1.2"`
- `"minecraft:block.note_block.harp 1.0 2.0"`

Sounds only play in the in-game (post-spawn) path. They have no effect during
the pre-spawn blocking phase.

### Showing a screen command

```
/bia screen <id>            Show screen to yourself (must be in-game)
/bia screen <id> <player>  Show screen to another online player
/bia screen reset <player>          Reset every screen's "closed forever" checkbox for a player
/bia screen reset <player> <id>     Reset just one screen's "closed forever" checkbox for a player
```

Tab completion is available for `<id>` (lists all configured screen IDs) and
`<player>` (lists online players). The same tab completion applies to
`/bia add <player>`, `/bia rm <player>`, and `/bia recover <player>`.
Server operators always pass those checks, even when the permission node is not
granted to them through a permissions plugin.
`/bia screen reset` requires OP, same as `/bia screen`.

---

## Toast Notifications

AuthMeBia can show the small vanilla advancement-style toast popup in the
corner of the screen on certain player milestones. Each toast is defined in
`notifications.toasts` in `config.yml`.

### Defining a advencement 

```yaml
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
```

### fields

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `name` | string | required | Identifier, used for logging and with `/bia notifier` |
| `check` | string | required | Which event triggers this toast (see below) |
| `title` | string | `""` | Larger, bottom line of the toast. Full MiniMessage. |
| `content` | string | `""` | Toast description text. Full MiniMessage. |
| `icon` | string | required | Minecraft item id shown on the toast, e.g. `minecraft:diamond` |
| `sound` | string | `""` | Sound played when the toast appears (see sound format above) |
| `delay` | int | required | How long the toast stays visible, in seconds (approximate) |
| `frame` | string | `task` | `task`, `goal`, or `challenge` — see the client limitation note below |

### `check` values

| Value | Fires on |
|-------|----------|
| `first_register` | The player's very first successful registration |
| `first_login` | The player's very first successful login |
| `first_message` | The player's first chat message this session |
| `first_advancement` | The player's first advancement/achievement this session |

Each toast only ever fires once per player per `check`.
### Previewing a advencement custom(`/bia notifier`)

```
/bia notifier <toast_name> <player> show [seconds]
```

Shows custom title advenment to an online player for testing/fun.So preview a
toast never affects whether it still fires for real later. `[seconds]`
optionally overrides the configured `delay` for this preview only.

---

## Old Client Compatibility

The Dialog UI used for register/login menus only exists from
Minecraft 1.21.6 (protocol 771) onward. Clients on an older version
(connecting through ViaVersion ) cannot render a dialog packet at
all |  if one is sent anyway, the connection just sits there until the
server's own network read-timeout eventually kicks the player, which looks
like the connection freezing before a disconnect.

AuthMeBia checks each connecting client's protocol version, on both the
pre-spawn (`dialog.menu: true`) and post-spawn (`dialog.menu: false`) paths,
before ever sending a dialog. Clients below `dialog.min_protocol_version`
skip every AuthMeBia dialog and authenticate with AuthMe's plain `/login`
and `/register` commands instead -- the freeze-then-kick never happens.
See the `dialog.min_protocol_version` comment in `config.yml` for details.

---

### AuthMe dialog check

AuthMe itself has its own optional native dialog feature
(`settings.registration.dialog.preJoin.enable` /
`settings.registration.dialog.postJoin.enable` in AuthMe's `config.yml`). If
that is left enabled alongside AuthMeBia's dialogs, players would see two
separate dialog systems fighting over the same login/register flow. On
startup, AuthMeBia reads AuthMe's `config.yml` and logs a console warning if
either of those settings is on, so the conflict is caught before players run
into it. Disable them in AuthMe's own config to resolve the warning.

---

## Bypass List (`data/<uuid>/data.yml`)

Some players need to skip every authmebia dialog same pre-spawn / post-spawn  
authenticate with AuthMe's own command `/login` and `/register`.

### Commands

| Command | Permission | Effect                                         |
|---------|------------|------------------------------------------------|
| `/bia add <player>` or `/authmebia add <player>` | `authmebia.bypass` or OP | Adds the player to the bypass dialog list   |
| `/bia rm <player>` or `/authmebia rm <player>` | `authmebia.bypass` or OP | Removes the player from the bypass dialog list |

The target player must either be online right now, or have joined this
server before (so the server already has their UUID cached). New players
who have never connected cannot be added by name in advance.

### Storage format

All per-player data (bypass list, admin-forced recovery, shown toasts,
dismissed custom screens) is merged into a single file at:

```
plugins/AuthMeBia/data/<uuid>/data.yml
```

```yaml
name: Dragonlucky
uuid: 069a79f4-44e9-4726-a5be-fca90e38aaf5
added: "2067-09-22T10:15:30Z"
bypass: true
recover: false
toasts_shown:
  - first_login
dismissed:
  - welcome_notice
```

| Field | Description |
|-------|--------------|
| `name` | The player's name at the time they were last added/flagged |
| `uuid` | The player's UUID (also the folder name) |
| `added` | UTC timestamp (ISO-8601) of when the bypass entry was created |
| `bypass` | Whether the player is on the bypass list |
| `recover` / `recover_requested` | Admin-forced password reset flag and its timestamp |
| `toasts_shown` | List of toast names already shown to the player |
| `dismissed` | List of custom-screen ids the player has permanently dismissed |

This file used to be split across three separate files (`player.yml`,
`toasts.yml`, `dismissed_screens.yml`) under the same `data/<uuid>/`
folder. If any of those legacy files are still present when a player's
data is next read, AuthMeBia automatically merges them into `data.yml`
in place -- nothing is lost, and the old files are left on disk (unused)
rather than deleted, purely as a safety margin.

---

## Welcome (`welcome.json`)

The welcome is generated when a player registers and (optionally) posted
to a Discord webhook. It is built from canvas in `welcome.json`.

Enable the feature in `config.yml`:

```yaml
welcome_image:
  enabled: true
```

If `discord.enabled` is `true` and a `discord.webhook_url` is set, the image is
also sent to that webhook. Webhook URLs must use `https`. When `welcome_image.enabled` is false, Discord still
receives the text notification, so registrations performed through AuthMe's
own `/authme register` command are reported too.

```yaml
discord:
  enabled: true
  webhook_url: "https://discord.com/api/webhooks/..."
  register_first:
    enabled: true
    title: "Newbie :D"
    content: "**{player}** has registered. {player_avatar}"
  register:
    enabled: true
    title: ""
    content: "**{player}** has registered. {player_avatar}"
```

`register_first` is used for a player's first registration in the current join
session (normally their first-ever join), `register` for every other
registration — including a player who was unregistered and registers again.
Each section can be turned off with `enabled: false`. `title` and `content`
support MiniMessage (converted to Discord markdown: bold, italic, underline,
strikethrough, spoiler, links; colors are ignored because Discord text has
none) and the placeholders `{player}` and `{player_avatar}`. The latter is
removed from the text and shows the player's skin as a thumbnail. The rendered
head is uploaded together with the webhook message, so no external avatar
service (Crafatar, mc-heads, etc.) is required. The skin comes from the
player's profile texture; when the profile has none — an offline-mode server
without a skin plugin — the name is looked up on the Mojang API instead
(profile → UUID → skin URL), with results cached for 10 minutes so repeated
notifications do not hit the rate limit. If neither source has a skin, no
thumbnail is attached (the message itself is still sent). When
`welcome_image.enabled` is true, the same title/content are used as the image
caption.

### fields

| Field           | Type   | Required | Description |
|-----------------|--------|----------|-------------|
| `welcome_size`  | object | yes | Canvas size: `{ "width": ..., "height": ... }` |
| `welcome_style` | string | no  | Free-form label for your own reference (not read by the plugin). |
| `radial`        | number | no  | Corner radius in pixels. `0` or omitted = square corners. |
| `layers`        | array  | yes | List of layer objects drawn onto the canvas. |

### Layer objects

Every layer is a JSON object inside the `layers` array.

| Field   | Type   | Applies to        | Description |
|---------|--------|-------------------|-------------|
| `name`  | string | all               | Identifier. `background` and `player_name` are special (see below). |
| `z`     | number | all               | Stacking order — lower values are drawn first (further back). |
| `x`     | number | non-background    | X position in pixels (top-left corner). |
| `y`     | number | non-background    | Y position in pixels (top-left corner). |
| `size`  | number | image / text      | For images: width and height in pixels (square). For text: font size in pixels. |
| `color` | string | background / text | Hex color, e.g. `"#1a1a2e"`. |
| `patch` | string | image             | Path to a local file (relative to the plugin data folder), or `"{player_avatar}"`. |
| `url`   | string | image             | Remote image URL. Ignored if `patch` is set. |
| `font`  | string | text              | Font family name installed on the server's JVM/OS, e.g. `"Arial"`. |

#### `background` layer

A layer named `"background"` always fills the entire canvas, in this priority:

1. `color` filled first (flat background).
2. `patch` drawn on top if present (local image file).
3. If no `patch`, `url` is drawn instead.

#### `player_name` layer

A layer named `"player_name"` draws the joining player's username using its
`color`, `font`, and `size`, positioned at `x`/`y`.

Any other text layer (has `color` + `font` but a different name) draws its
`name` value as static text — useful for captions or titles.

#### Player avatar (`patch: "{player_avatar}"`)

Draws the rendered player head at `x`/`y` with `size` in pixels. The skin
source is the same as for the Discord thumbnail: the player's profile texture
first, then a Mojang API lookup by name on offline-mode servers without a skin
plugin (cached for 10 minutes). Without any skin the layer is skipped.

```json
{
  "name": "avatar",
  "z": 1,
  "patch": "{player_avatar}",
  "x": 20,
  "y": 20,
  "size": 160
}
```

### Full example

```json
{
  "welcome_size": { "width": 800, "height": 200 },
  "welcome_style": "horizontal",
  "radial": 16,
  "layers": [
    { "name": "background", "z": 0, "patch": "background.png", "color": "#1a1a2e" },
    { "name": "avatar", "z": 1, "patch": "{player_avatar}", "x": 20, "y": 20, "size": 160 },
    { "name": "player_name", "z": 2, "color": "#ffffff", "font": "Arial", "size": 48, "x": 200, "y": 80 },
    { "name": "Welcome to the server!", "z": 2, "color": "#aaaaaa", "font": "Arial", "size": 20, "x": 200, "y": 130 }
  ]
}
```