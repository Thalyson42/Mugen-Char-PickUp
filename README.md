# MugenA Select Screen

An Android app to manage the character and stage selection of a game folder without editing `select.def` by hand.

It was made to work with **[MugenA](https://github.com/Thalyson42/MugenA)**, the Android port of M.U.G.E.N. It may also work with M.U.G.E.N and Ikemen GO folders, since they use a similar `select.def`, but **it was not tested with either of them**.

## Quick start

1. Install the APK (see [Getting the APK](#getting-the-apk)).
2. Open the app and pick the **game folder**: the one that contains `data/`, `chars/`, `stages/` and `sound/`.
3. On the home screen choose **Character Selection**, **Stage Selection** or **Arcade Matches Config**.
4. Every change is saved to `select.def` right away. Before the first change of each session, the original is copied to `select.def.bak`.

## Features

### Home screen
Three entries: Character Selection, Stage Selection and Arcade Matches Config. The menu lets you change the game folder, reload `select.def`, or pick the `select.def` / `system.def` by hand (see [Which select.def is edited?](#which-selectdef-is-edited)).

### Character Selection
An interactive grid like the game's select screen. The grid size comes from `rows` and `columns` in the motif's `system.def` (read-only).

- **Select** a cell by tapping it. **Long-press and drag** to move a character: drop on an empty cell to move, on an occupied one to swap.
- **Update char list**: compares the `chars/` folder with `select.def`. New characters go to the first empty cells (or the end); characters whose folder is gone are removed. The same cleanup runs when the folder is opened.
- **Stage**: assign a stage to the selected character. The options are the stages in `[ExtraStages]`, `random`, or none.
- **Music**: assign a music file from the `sound` folder.
- **Order**: assign an order number from 1 to 30.
- **Empty cell**: **Add…** (pick a character `.def` inside `chars/`) or **Add randomselect**.
- **Remove**: takes the character out of `select.def`; its cell stays empty.
- **Undo**: up to 50 steps.

### Stage Selection
Lists the stages in the `[ExtraStages]` section of `select.def`. Each one shows a picture built from the stage's own `.sff`.

- **Update list**: scans the `stages/` folder and adds every stage `.def` that is not in `[ExtraStages]` yet.
- **Add stage…**: adds one stage `.def` by hand.
- **Remove**: removes the stage from `[ExtraStages]`.
- **Layout** button: switch between a 2-column grid (tap a stage to see it enlarged) and a **single column** where every stage is a wide picture that shows more of the scenery (everything the camera can reach: sides, top and bottom).

The stage picture is a static composition of the stage's background layers (normal, parallax and animated layers, tiling and transparency, first animation frame, camera at its start position). It is an approximation: camera movement and `BGCtrl` effects are ignored.

### Arcade Matches Config
Edits `arcade.maxmatches` and `team.maxmatches` of the `[Options]` section (up to 30 entries each).

## What the app changes

Only `select.def`: the `[Characters]` lines, `[ExtraStages]` and the two `[Options]` keys above. Comments, other sections, line endings and accents are kept. `system.def` is never written, only read.

When a character gets a stage, music or order, only known parameters (`music`, `order`, ...) are written. If a line has parameters but no stage, `random` is written in the stage position, because MugenA always reads the second field as the stage.

### Which .def is used for a character
For an entry like `kfm`, the app looks inside the character's folder for the `.def` with the same name as the folder. If there is none, it uses the first `.def` in the folder that is a real character (its `[Files]` section names a sprite file and a cns/st/cmd/anim file). Entries that write the `.def` explicitly (`ryu/ryu_alt.def`) are respected.

### Which select.def is edited?
The app follows MugenA's layout: the motif comes from `motif =` in `data/mugen.cfg` (default `data/MugenA/system.def`; `data/system.def` and any `data/<folder>/system.def` are tried as fallbacks). The `select` file named in `[Files]` of that `system.def` is used (usually `data/select.def`), looking in the motif folder first and then in `data/`. The path in use is shown at the top of the screen.

If the app finds nothing or the wrong file, use **Menu → Choose select.def…** / **Choose system.def…**. The choice is kept until you change the game folder or use **Back to automatic detection**.

## Getting the APK

1. Open the **[Releases](https://github.com/Thalyson42/Mugen-Char-PickUp/releases)** page of this repository and pick the latest version.
2. Download `MugenA-Select-Screen.apk` from its **Assets**.
3. On the phone, open the file and install it (allow "install unknown apps" for the app you used to open it).

The app id is `com.mugena.select`, so it installs as a new app next to older builds that used another id. Every APK uses the same signature (`app/pickup.keystore`) and an ever-growing `versionCode`, so new builds update the previous one. The key is in the repository on purpose; it does **not** protect against a fake APK with the same signature. For personal use that is fine; if you publish the app, generate a private key and keep it in GitHub *Secrets*.

## Known limitations

- A folder inside `Android/data/...` does not work on Android 11+ (the system blocks access by other apps). Use a folder in internal storage, Documents, etc.
- **Portraits** come from sprite 9000,0 of each character's `.sff` (SFF v1 and v2: RLE8, RLE5, LZ5, PNG). Without a usable portrait the cell shows the name.
- An empty position is written as the line `empty` (a single constant, `SelectDef.EMPTY_TOKEN`).
- Characters with `exclude=1` do not appear in the grid and are written after the grid cells when saving.
- `slot = { ... }` blocks appear as one cell (first name + `×N`) and move/remove together; their parameters are not editable. A slot is only dropped by the cleanup when none of its characters is left. Zipped characters (`pack.zip:char.def`) are never dropped.
- The cleanup does nothing if `chars/` cannot be listed, so an unreadable folder never wipes the list. Use **Undo** if something was removed by mistake.
- Comments right above an entry travel with it when it is moved.

## Structure

```
core/   Pure Kotlin (no Android): select.def parser/writer, character line and section editing, grid rules, file locator, .sff reader, stage preview. Has tests.
app/    Android app (Jetpack Compose): folder access (SAF), ViewModel and screens.
```

Build locally: open the folder in Android Studio, or `./gradlew :core:test :app:assembleDebug` (JDK 17 + Android SDK 34).

## Credits

- Engine: [MugenA](https://github.com/Thalyson42/MugenA).
- The `.sff` decoders in `core/.../Sff.kt` follow the open-source (MIT) Ikemen GO image reader.
