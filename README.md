# NET RADAR X — Ultimate Data Intelligence

Android 10+ / OPPO F11 Android 11 target. Kotlin + Jetpack Compose. No ads, telemetry, account or external servers. Source candidate; only a successful CI build establishes compilation, and physical-device validation remains essential.

Features: mobile/Wi-Fi usage by UID, foreground/background stats, local history, estimated screen-off traffic, plan budget, daily alerts, three themes, optional overlay, local selective VPN, separate mobile/Wi-Fi/screen-off/background rules and opt-in daily mobile quota blocks. The firewall polls approximate conditions; not guaranteed instant, shared UIDs may group apps, background events may be incomplete, and an ambiguous active network does not enforce network-specific rules. The VPN denies traffic for selected apps and does not forward or inspect allowed traffic. Optional blocked packet destination log records IP/port only, without reliable application attribution. No full allowed-connection/domain inspection, exact per-SIM split, carrier billing, or root-level control. Android allows one VPN; reboot requires firewall reactivation. Monitoring may be stopped by OEM battery policies. Screen-off and plan statistics are estimates. No payloads or traffic logs uploaded.

## Build
GitHub Actions runs unit tests, lint and assembleDebug. Download APK artifact only after successful run. Debug-signed APK is a test candidate, not a production release. Verify on real OPPO before daily reliance.

## Acceptance
Grant Usage access, start monitoring; compare same-period usage with Android settings; test Wi-Fi and mobile separately; test block/unblock using a nonessential app, switch networks and screen state; verify unselected apps work. Test quota cutoff after stats update, VPN revocation, overlay permission, themes, reboot, battery use and notifications. No app can guarantee 100% traffic attribution without OS privileges. Repository is public: never commit personal traffic logs or keys.
