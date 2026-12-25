# Keep Android system-bound services and entry points
-keep class com.keyshield.otpkeyboard.IosOtpInputMethodService { *; }
-keep class com.keyshield.otpkeyboard.OtpNotificationListenerService { *; }
-keep class com.keyshield.otpkeyboard.OtpAccessibilityService { *; }
-keep class com.keyshield.otpkeyboard.FloatingKeyboardTriggerService { *; }
-keep class com.keyshield.otpkeyboard.FloatingOtpBubbleService { *; }
-keep class com.keyshield.otpkeyboard.OtpFallbackHelper { *; }
-keep class com.keyshield.otpkeyboard.MainActivity { *; }
