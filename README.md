# PS Controller Overlay - Android APK

A floating on-screen PlayStation controller overlay for Android that works over any app or game.

## Features

- **Full PlayStation Layout**: D-Pad, Action Buttons (△ ○ × □), Shoulder Buttons (L1/R1/L2/R2), Dual Analog Sticks
- **Floating Overlay**: Works on top of any app/game using `SYSTEM_ALERT_WINDOW` permission
- **Touch Injection**: Uses Accessibility Service to simulate touches in the underlying app
- **Draggable**: Move the overlay anywhere on screen via the handle
- **Analog Stick Emulation**: Visual feedback with touch-to-move analog sticks

## How to Build (No Android Studio Required)

### Option 1: GitHub Actions (Recommended - Cloud Build)

1. **Create a GitHub repository** and push this project:
   ```bash
   git init
   git add .
   git commit -m "Initial commit: PS Controller Overlay"
   git branch -M main
   git remote add origin https://github.com/SEU_USUARIO/ps-controller-overlay.git
   git push -u origin main
   ```

2. **GitHub Actions will automatically build the APK**:
   - Go to your repository on GitHub
   - Click **Actions** tab
   - Wait for the "Build APK" workflow to complete
   - Download the APK from **Artifacts** (ps-controller-overlay-debug-apk)

### Option 2: Local Build (if you install Android SDK)

```bash
# Linux/Mac
./gradlew assembleDebug

# Windows
gradlew.bat assembleDebug
```

APK will be at: `app/build/outputs/apk/debug/app-debug.apk`

## Installation & Setup

1. **Install the APK** on your Android device (enable "Install from unknown sources")

2. **Open the app** and grant permissions:
   - **"Permissão de overlay"** → Enable "Display over other apps"
   - **"Acessibilidade"** → Enable "PS Controller Overlay Service"

3. **Tap "Start Controller Overlay"** - the gamepad appears floating

4. **Use in any game/app** - the overlay stays on top

## How It Works

| Component | Purpose |
|-----------|---------|
| `MainActivity` | Permission requests and overlay toggle |
| `FloatingControllerService` | WindowManager service managing the overlay view |
| `PSAccessibilityService` | Injects touch events into underlying apps |
| `overlay_gamepad.xml` | Visual PlayStation controller layout |

## Permissions Required

- `SYSTEM_ALERT_WINDOW` - Draw overlay over other apps
- `BIND_ACCESSIBILITY_SERVICE` - Simulate touches globally
- `FOREGROUND_SERVICE` - Keep overlay running

## Customization

Edit `overlay_gamepad.xml` to:
- Change button positions/sizes
- Modify colors in drawable XML files
- Add/remove buttons

## Limitations

- Accessibility service must be enabled manually (Android security)
- Some games block accessibility injection (anti-cheat)
- Analog sticks simulate D-Pad directions (basic implementation)

## License

MIT License - Feel free to modify and distribute.