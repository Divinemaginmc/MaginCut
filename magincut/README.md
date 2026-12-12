# MaginCut Android notes

- **App module:** `src/crates/magincut-android/android/app`
- **Android namespace and install ID:** `com.magin.cut` (`com.magin.cut.debug` for debug installs). UniFFI generates `com.magin.cut.core` for `libmagincut_android.so`. The `concat-*` engine crates keep their names.
- **Default video canvas:** 9:16 (1080 × 1920). Photo, Collage, and AutoCut modes can choose their own framing. Aspect ratio changes are undoable.
- **Build:** see the [root README](../README.md). There is no browser app or web build. Keep the existing Cargo, Gradle and NDK pins until the baseline Android CI build passes.

## Upgrading and signing

- The install ID did not change. Earlier MaginCut drafts are adapted when opened; built-in effect IDs and timeline metadata are written under the new names on the next save. Filenames, titles, and unrelated package IDs are not changed. Existing app preferences are copied without overwriting newer values. This does not import another app’s private data.
- Build properties use `magincut.`, for example `-Pmagincut.abis=arm64-v8a`. Only a successful, signed tag build can create the `magincut-android-<version>.apk` draft release.

### Test APK without a release key

If [Releases](https://github.com/Divinemaginmc/MaginCut/releases) has a **test prerelease** (`test-v…`), download its `.apk` asset directly. It uses the debug install ID `com.magin.cut.debug`, so it won't replace the release app. A fresh runner's debug key can differ from an earlier test build's key; an incompatible update won't install over the old test app.

To build a test APK, open a pull request with Android changes or pick a **branch** in **Actions → Release → Run workflow**. Once the run succeeds, download the `test-apk` artifact and extract `magincut-android-<version>-test.apk`. To publish directly from a successful **manual** build, create the lightweight tag `test-v<version>-<first nine characters of the build commit>` on that commit. Then run **Release** again on the same branch with that run's ID in `publish_test_run`. The workflow verifies the tag and APK and publishes a separate test prerelease. It doesn't rebuild the app or replace the signed release.

### Signed APK in GitHub Releases

1. Use the same private Android keystore as any existing MaginCut release. For a first release only, create a release key in Android Studio (**Build → Generate Signed App Bundle / APK**) or with JDK `keytool`. Back it up privately; losing it can prevent in-place updates.
2. On the repository, open **Settings → Secrets and variables → Actions**. Add the four repository secrets below. Do not commit the keystore, put it in an artifact, or share it or its passwords in chat.

   | Secret | Value |
   |---|---|
   | `MAGINCUT_KEYSTORE_BASE64` | Base64 encoding of the keystore file, on one line |
   | `MAGINCUT_KEYSTORE_PASSWORD` | Keystore password |
   | `MAGINCUT_KEY_ALIAS` | Alias of the release key |
   | `MAGINCUT_KEY_PASSWORD` | Password for the release key |

3. Run the release workflow on the matching version tag. If it failed only because signing was missing, rerun that failed run after adding the secrets. For new app code, set the new version and version code in `gradle.properties` and create a new tag rather than replacing an existing one. Check the resulting draft before publishing.

The workflow still accepts a complete legacy signing secret set if the new keystore is not configured. For local signing, set `MAGINCUT_KEYSTORE` to the keystore path and use the same password and alias environment names as the workflow.

## Device smoke test

1. Cold-start the app. Check the mint mark assembles and the Studio screen appears. With Android animations disabled, the brand should appear without animation. Verify the launcher icon, Settings → About, and the share target all say MaginCut.
2. Start a project and select a video and a photo on different picker tabs. Both should stay selected and follow their selection order. Deny media access and verify the Android picker fallback. Reopen the latest draft from **Continue editing**. In **Projects**, combine a search with the **Video** or **Photo** filter; **Select shown** must never select a hidden draft.
3. Import a landscape video from **New project**. The aspect chip should still say **9:16**. Switch to **Original**, then undo. Toggle **Expand timeline tracks**: the visible track area should grow without changing zoom or moving the playhead.
4. Use the arrows flanking Play to move one frame backwards and forwards. Select a clip, move inside it, and try **Precision tools → Trim start / Trim end**. Verify undo restores the exact cut and that trim is disabled at the edge it would leave unchanged.
5. Use the flag in the Timeline header to add a marker. In **Precision tools**, tap it to jump, rename or remove it, and undo. Reopen the draft to verify the marker persists and the original sound still plays. Move an overlay clip or trim an edge near the marker to test snapping. Toggle **Thirds** or **Safe zones** and verify the guides stay in the preview and are not exported.
6. Find **Logo reveal** through tool search or Text. Insert it as an intro or outro; verify that it is silent, editable, and rendered with the rest of the cut. Test portrait and landscape, plus an outro after a title or soundtrack that extends beyond the main track. No logo is added unless you choose it.
7. From **Export**, choose **24 fps** or **25 fps**, set a manual bitrate and reset it to Auto, then reopen the sheet to verify the selections. Save an MP4, a GIF, and a current-frame JPEG. Verify **Open** and **Share** only appear after publication to the gallery. Test cancelling a long export and immediately starting a new one. On a low-storage test device, verify that **Retry save** reuses the finished render.
8. Install the renamed build over a same-signed earlier MaginCut build with an effect, an audio filter, a transition, captions and favorite tools. Reopen the draft, verify the tools and settings, then save and reopen it again.
9. Repeat import, editing, and export on a narrow Android phone and at the largest system font size. Check TalkBack labels for transport, media selection, timeline actions, and export settings. Check that the export button stays visible while its settings scroll.

The Android Gradle project has JVM tests for frame math, trim guards, snapping, export defaults, and pane sizing (`./gradlew testDebugUnitTest`). With native host dependencies set up, `cargo test -p magincut-android magincut_first_import` and `cargo test -p magincut-android studio_markers` from `src` cover the import canvas and marker persistence through the Rust bridge. `cargo test -p magincut-android legacy_draft` exercises the draft naming migration.

## Brand assets

- The MaginCut mark is in `docs/images/magincut.svg`, the Android adaptive icon, and `StudioBrand.kt`. `docs/images/magincut-512.png` is a raster of the same mark.
- The `magin-x-*.webp` README artwork uses a generated mountain scene, the in-app Studio ridge, and interface illustrations composed from the Android layouts. The images are not device captures.
- The Studio header uses `studio_ridgeline.webp`, generated as a local scenic illustration. It is not downloaded or inserted into user projects.
- The silent H.264 logo reveals are bundled in `app/src/main/assets/studio`. Regenerate them from this checkout with Python, Pillow, and an FFmpeg build with `libx264`: `python magincut/tools/render_logo_bumper.py`. Set `FFMPEG` to its binary if it is not on `PATH`.
