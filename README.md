# Brave Settings Lock

A headless Xposed module for **Brave Browser on Android** that lets you lock any individual Settings menu item behind a password.

Works on both:

- **[Vector](https://github.com/JingMatrix/Vector)** (rooted devices via Magisk / KernelSU + Zygisk)
- **[LSPatch](https://github.com/JingMatrix/LSPatch)** (non-root devices via Manager mode or Integrated APK patching)

<p align="center">
  <img src="assets/demo.gif" width="280" alt="Brave Settings Lock Demo" />
</p>

## Behavior

- **No launcher icon & stealth UI**: Locked rows look identical to unlocked rows.
- **Search Settings hidden**: Automatically hides Brave's **Search settings** bar (`View.GONE`) so locked submenus cannot be bypassed via Settings Search.
- **Long-press an unlocked item**: Opens **Create Password**. Enter any non-empty string and tap **Lock** to protect that item.
- **Tap a locked item**: Prompts **Enter Password**. Entering the correct password navigates into that submenu or executes the preference once while keeping the item locked for future taps.
- **Long-press a locked item**: Prompts **Delete Password**. Entering the current password removes the lock permanently.

Passwords are hashed per item with **PBKDF2-HMAC-SHA256** (16,384 iterations, random 16-byte salt) and stored in Brave's private `SharedPreferences` (`MODE_PRIVATE`), so both Vector and LSPatch Integrated Mode work without IPC permissions.

## Supported Brave Packages

- `com.brave.browser` (Stable)
- `com.brave.browser_beta` (Beta)
- `com.brave.browser_nightly` (Nightly)
- `com.brave.browser_dev` (Dev)
- `com.brave.browser_default` (Custom / Debug builds)

## Installation

### Vector (Root)

1. Install the module APK.
2. Open **Vector Manager** → **Modules** → enable **Brave Settings Lock**.
3. Confirm Brave is checked in the module scope and force-stop/relaunch Brave.

### LSPatch (No Root)

1. Install the module APK (for Manager mode) or embed it directly (for Integrated mode) in **LSPatch**.
2. Patch your Brave APK using LSPatch, install the patched Brave APK, and ensure **Brave Settings Lock** is enabled in its module scope.

## Building & Testing

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug assembleRelease
python3 scripts/check_api102_apk.py app/build/outputs/apk/debug/brave-settings-lock-v1.0.0-debug.apk
```

## License

Licensed under the [GNU General Public License v3.0](LICENSE). This is an independent third-party module that interoperates with Brave Browser's public Android UI/framework APIs without redistributing any Brave source code or trademarked assets.
