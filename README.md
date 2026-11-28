<p align="center">
  <img src="assets/MediAsync.svg" width="50%;" alt="rusm logo">
</p>
<h1 align="center">MediAsync</h1>

MediAsync copies photos, music and videos from an Android phone to your
computer using `adb`. It ships with two front ends:

* the original command line interface;
* an iPod Classic 5 style graphical interface (Java Swing, no extra runtime
  dependencies).

## Requirements

* Java 21
* Android platform-tools (`adb`) available in `PATH`, or installed through
  `ANDROID_HOME` / `ANDROID_SDK_ROOT`
* GraalVM.

## Run the graphical interface

```bash
./gradlew runGui
```

or start the normal entry point with the GUI flag:

```bash
./gradlew run --args="--gui"
```

The GUI starts with the same options the CLI accepts, for example:

```bash
./gradlew run --args="--gui --remoteRoot /sdcard/DCIM --noRecursive"
```

### Controls

| Action | Mouse / keyboard |
| --- | --- |
| Scroll a list | Rotate or drag the click wheel, mouse wheel, `Up` / `Down` |
| Select | Center button, `Enter`, or click a row twice |
| Back | `MENU`, `Esc`, `Backspace` |
| Play / pause | Bottom wheel button or `Space` |
| Previous / next track | Left / right wheel buttons or `Left` / `Right` |
| Browse photos | Side wheel buttons or arrow keys |

The **Settings** screen edits the remote folder, destination, recursive scan,
delete-after-sync, cache TTL, and device serial. Changes apply to the next sync.

## Run the command line interface

```bash
./gradlew run --args="--help"
```

Common options:

```text
-s,  --serial            force a device serial
-rR, --remoteRoot        remote folder to scan (default /sdcard/DCIM)
-cL, --customLocation    put everything in one local folder
-R,  --noRecursive       scan only the top folder
-V,  --verbose           print per-file progress
-t,  --ttlDays           clean stale cache files after N days
-d,  --deleteAfterSync   delete remote files after a successful copy
-g,  --gui               open the iPod style interface
```

## Tests

```bash
./gradlew test
```

## Build into native image
Install GraalVM 21, then run: 
```bash 
./gradlew buildNative
```

## License

Licensed under __GNU GPL v3__. See [LICENSE](LICENSE).

externals: 
 - _ADB_ under __Apache 2.0__.
 - _Adwaita Icon Theme_ under __LGPL v3 or CC-BY-SA v3__.
