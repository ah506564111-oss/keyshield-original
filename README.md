# KeyShield OTP Keyboard (v5.1 — Locked-Keyboard Floating OTP Pad, Multi-Stage Auto-Fill & Non-PTA Guide)

Built for **non-PTA Android phones** paired with a **PTA keypad phone holding the bank SIM**.

## What’s Included in v5.1
- **Works Even When the Keyboard Stays Closed (Soneri Bank Fix)**: `OtpAccessibilityService` now runs a 3-stage injection pipeline (`ACTION_SET_TEXT` → `ACTION_PASTE` → `dispatchGesture` tap-to-wake) so OTPs fill into banking screens even when Android never opens the soft keyboard.
- **Floating Mini OTP Keypad Overlay**: On locked OTP screens (where the bank disables manual typing / hides the keyboard), KeyShield auto-shows a `FLAG_NOT_FOCUSABLE` floating **OTP Pad** bubble. Tap it to enter digits manually (from your keypad phone) without stealing focus from the bank app, then tap **Fill Now** to inject.
- **Live Non-PTA Diagnostics Inside the App**: Shows live readiness status for Keyboard Enabled, Default Keyboard, Notification Access, Background Accessibility Auto-Filler, and Floating OTP Bubble overlay right on the phone.
- **One-Click PC ADB Setup Scripts**: `setup-permissions-windows.bat` (Windows) and `setup-permissions-mac-linux.sh` (Mac/Linux) at the ZIP root.
- **Zero `INTERNET` Permission**: 100% offline on-device processing.

## Verified Bank Support Contacts
- **Soneri Bank UAN**: `+92 21 111 766 374` (or Soneri Internet Banking in browser)
- **Easypaisa Helpline**: `3737` (Telenor) or `042-111-003-737` (other networks)

## Build the APK on GitHub
1. Upload the unzipped root files (including `.github/workflows/build-apk.yml`) to a new GitHub repository.
2. Open **Actions** → **Build Android APK** → **Run workflow**.
3. Download `app-debug.apk` from the completed job artifacts and install on your Android phone.
