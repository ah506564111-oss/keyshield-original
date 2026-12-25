#!/usr/bin/env bash
set -euo pipefail

PKG="com.keyshield.otpkeyboard"
echo "======================================================"
echo " KeyShield OTP Keyboard — One-Click Android ADB Setup"
echo "======================================================"
adb devices

echo "[1/4] Enabling KeyShield OTP Keyboard keyboard..."
adb shell ime enable "$PKG/.IosOtpInputMethodService"
adb shell ime set "$PKG/.IosOtpInputMethodService"

echo "[2/4] Granting Notification Access (Gmail / WhatsApp / SMS)..."
adb shell cmd notification allow_listener "$PKG/.OtpNotificationListenerService"

echo "[3/4] Enabling Background Accessibility Auto-Filler..."
adb shell settings put secure enabled_accessibility_services "$PKG/.OtpAccessibilityService"
adb shell settings put secure accessibility_enabled 1

echo "[4/4] Allowing Floating OTP Bubble Overlay..."
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow

echo "Done! All one-time permissions are granted for $PKG."
