# MugenA Select Screen

Android app to manage the character and stage selection of your game folder without editing `select.def` by hand.

## What it does

**Character Selection**
- **Update char list**: compares the `chars/` folder with `select.def`. New characters go to the first empty grid cells (or the end); characters whose folder is gone are removed from the list. The same cleanup runs when the app opens the folder.
- **Interactive grid** like the game's select screen: tap to select, **long-press and drag** to move (drop on an empty cell to move, on an occupied one to swap).
- **Per-character options** (select a character): **Stage** (any stage listed in `select.def`, `random`, or none), **Music** (any file in the `sound` folder) and **Order** (1 to 30).
- **Empty cell**: *Add…* (pick a `.def` inside `chars/`) or *Add randomselect*.
- **Remove**: the character leaves `select.def` and its cell stays empty.
- **Undo** (up to 50 steps) and an automatic backup: before the first change of each session the original is copied to `select.def.bak`.

**Stage Selection**
- Shows the stages in `select.def` (`[ExtraStages]` plus the ones characters use) with the picture stored in each stage's `.sff` (sprite 9000,0).
- **Update list** adds the stage `.def` files found in the `stages/` folder that are not in `select.def` yet. **Add stage…** adds one by hand. **Remove** takes a stage out of `select.def` (and clears it from the characters that use it).

**Arcade Matches Config**
- Edits `arcade.maxmatches` and `team.maxmatches` of the `[Options]` section (up to 30 entries each).

The app only edits `select.def`: the `[Characters]` lines, `[ExtraStages]` and those two `[Options]` keys. Everything else (comments, other sections, line endings, accents) is kept. It never writes `system.def`; it only reads it to know the grid size.

### Which .def is used for a character

For an entry like `kfm`, the app looks inside the character's folder for the `.def` with the same name as the folder. If there is none, it uses the first `.def` in the folder that is a real character (its `[Files]` section names a sprite file and a cns/st/cmd/anim file). Entries that write the `.def` explicitly (`ryu/ryu_alt.def`) are respected.

## Getting the APK (nothing to install)

1. Push this project to a GitHub repository.
2. Open the **Actions** tab: the *Build APK* workflow runs on every push (or click *Run workflow*).
3. When it ends, download the **MugenA-Select-Screen-apk** artifact (a .zip with the `.apk` inside).
4. On the phone, install the APK (allow "install unknown apps" for the app you used to open the file).

To publish a *Release*, create a tag such as `v0.3.0` (`git tag v0.3.0 && git push --tags`): the APK is attached automatically.

## Updating over an older version

Just install the new APK. Every APK of the project uses the same signature (`app/pickup.keystore`), the same `applicationId` (`com.ikemenselect`, kept on purpose so this installs as an update and not as a second app) and an ever-growing `versionCode`.

The key is in the repository on purpose so anyone can build an APK that updates the app. The consequence is that it does **not** protect against a fake APK with the same signature. For personal use that is fine; if you ever publish the app to other people, generate a private key and keep it in the GitHub *Secrets*.

## How to use

1. Open the app and pick the **game folder**: the one that contains `data/` and `chars/`.
2. The app finds the `select.def` the game uses and the grid size (`rows` and `columns` of the motif's `system.def`).
3. Use **Update char list** or edit the grid by hand. Every change is saved to `select.def` right away.
4. If the app cannot find (or finds the wrong) file, use **Menu → Choose select.def…** and **Choose system.def…** on the Character Selection screen. The choice is remembered until you change the game folder or use **Back to automatic detection**.

### Which `select.def` is edited?

On Android the copy inside the motif folder (for example `data/ikemen1/select.def`) is the one that counts, so the app follows it: it finds the motif's `system.def` (from `save/config.json` or `save/config.ini`; otherwise it tries `data/ikemen1/system.def`, `data/system.def` and any `data/<folder>/system.def`), uses the `select` set in `[Files]` and looks in the motif folder first and then in `data/`. The path in use is shown at the top of the screen.

## Known limitations

- A folder inside `Android/data/...` does not work on Android 11+ (the system blocks access by other apps). The game folder must be somewhere accessible (internal storage, Documents...).
- **Portraits**: each cell shows the portrait (sprite 9000,0 of the `.sff`). Reads SFF v1 and v2 (RLE8, RLE5, LZ5 and PNG). Transparent borders are cropped and, if 9000,0 does not look like a portrait, 9000,100 and 9000,1 are tried. Without a usable portrait the cell shows the name. Portraits are loaded only when a cell appears on screen. Stage pictures use the same reader.
- An empty position is written as the line `empty`. If your screenpack treats it differently, the marker is a single constant (`SelectDef.EMPTY_TOKEN`).
- Characters with `exclude=1` do not appear in the grid and are written after the grid cells when saving.
- `slot = { ... }` blocks appear as one cell (name of the first + `×N`) and move/remove together. Their parameters are not editable in the app. A slot is only dropped by the cleanup when none of its characters is left in `chars/`. Zipped characters (`pack.zip:char.def`) are never dropped.
- The cleanup does nothing if `chars/` cannot be listed, so an unreadable folder never wipes the list. Use **Undo** if it removed something by mistake.
- Comments right above an entry travel with it when it is moved.

## Structure

```
core/   Pure Kotlin (no Android): select.def parser/writer, character line and section editing, grid rules, file locator, .sff reader. Has tests.
app/    Android app (Jetpack Compose): folder access (SAF), ViewModel and screens.
```

Build locally: open the folder in Android Studio, or `./gradlew :core:test :app:assembleDebug` (JDK 17 + Android SDK 34).

## Credits

The `.sff` decoders in `core/.../Sff.kt` follow the open-source (MIT) Ikemen GO image reader.
