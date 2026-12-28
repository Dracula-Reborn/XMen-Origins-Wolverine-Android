package com.x360android.port;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Universal USB & Bluetooth external gamepad support for Android 10–15+.
 *
 * Mirrors AC Chronicles: Russia's controller pipeline:
 *  - Filters virtual/OEM sensor/headset/fingerprint devices.
 *  - Merges all connected physical controllers into Player 1 so any paired/plugged
 *    pad works even if another device occupies slot 0.
 *  - Handles mapped pads (Xbox, PS3/PS4/DualSense, Switch, 8BitDo, GameSir, Kishi)
 *    plus generic/unmapped HID fallback (KEYCODE_BUTTON_1..16 + hat + raw axes).
 *  - Handles analog triggers (LTRIGGER/RTRIGGER, BRAKE/GAS, fallback Z/RZ or RX/RY
 *    with trig-seen guard) and digital L2/R2 triggers.
 *  - Radial stick deadzone + smooth rescaling (0.08f, matching AC Russia).
 *  - Optional Nintendo A/B & X/Y face-button swap.
 *  - Hot-plug safe: disconnecting mid-press immediately releases that device's inputs.
 */
public final class UniversalGamepadManager implements InputManager.InputDeviceListener {
    public interface Sink {
        void onState(int buttons, float lt, float rt, float lx, float ly, float rx, float ry);
        void onGamepadActivity();
        void onDeviceListChanged(String summaryName, String eventToast);
    }

    // XInput bitmask constants (matches TouchControllerView)
    public static final int DPAD_UP = 0x0001;
    public static final int DPAD_DOWN = 0x0002;
    public static final int DPAD_LEFT = 0x0004;
    public static final int DPAD_RIGHT = 0x0008;
    public static final int START = 0x0010;
    public static final int BACK = 0x0020;
    public static final int L3 = 0x0040;
    public static final int R3 = 0x0080;
    public static final int LB = 0x0100;
    public static final int RB = 0x0200;
    public static final int A = 0x1000;
    public static final int B = 0x2000;
    public static final int X = 0x4000;
    public static final int Y = 0x8000;

    private static final int SONY_VENDOR_ID = 0x054C;
    private static final float STICK_DEADZONE = 2600f / 32767f; // ~0.0793, matching AC Russia
    private static final float ACTIVITY_STICK_THRESHOLD = 0.30f;
    private static final float ACTIVITY_TRIGGER_THRESHOLD = 0.20f;

    private static final String[] IGNORED_NAME_SUBSTRINGS = {
            "accelerometer", "uinput-", "fingerprint", "goodix", "fpc1020",
            "gpio-keys", "pwrkey", "headset", "qpnp_pon", "pmic",
            "touchscreen", "touch_dev", "sensors", "hall", "vibrator"
    };

    private static final class DeviceCaps {
        final String name;
        final int vendorId;
        final boolean hasLTrigger;
        final boolean hasRTrigger;
        final boolean hasBrake;
        final boolean hasGas;
        final boolean hasZ;
        final boolean hasRz;
        final boolean hasRx;
        final boolean hasRy;
        final boolean zIsUnsigned;
        final boolean rzIsUnsigned;
        final boolean rxIsUnsigned;
        final boolean ryIsUnsigned;
        final boolean useRxRyAsRightStick;
        final boolean useZAsTriggers;
        final boolean useRxRyAsTriggers;

        DeviceCaps(InputDevice dev) {
            this.name = dev.getName() != null && !dev.getName().trim().isEmpty()
                    ? dev.getName().trim() : "Controller";
            this.vendorId = dev.getVendorId();

            InputDevice.MotionRange rLt = getRange(dev, MotionEvent.AXIS_LTRIGGER);
            InputDevice.MotionRange rRt = getRange(dev, MotionEvent.AXIS_RTRIGGER);
            InputDevice.MotionRange rBr = getRange(dev, MotionEvent.AXIS_BRAKE);
            InputDevice.MotionRange rGs = getRange(dev, MotionEvent.AXIS_GAS);
            InputDevice.MotionRange rZ = getRange(dev, MotionEvent.AXIS_Z);
            InputDevice.MotionRange rRz = getRange(dev, MotionEvent.AXIS_RZ);
            InputDevice.MotionRange rRx = getRange(dev, MotionEvent.AXIS_RX);
            InputDevice.MotionRange rRy = getRange(dev, MotionEvent.AXIS_RY);

            this.hasLTrigger = rLt != null;
            this.hasRTrigger = rRt != null;
            this.hasBrake = rBr != null;
            this.hasGas = rGs != null;
            this.hasZ = rZ != null;
            this.hasRz = rRz != null;
            this.hasRx = rRx != null;
            this.hasRy = rRy != null;

            this.zIsUnsigned = rZ != null && rZ.getMin() >= -0.01f;
            this.rzIsUnsigned = rRz != null && rRz.getMin() >= -0.01f;
            this.rxIsUnsigned = rRx != null && rRx.getMin() >= -0.01f;
            this.ryIsUnsigned = rRy != null && rRy.getMin() >= -0.01f;

            boolean hasStandardTriggers = hasLTrigger || hasRTrigger || hasBrake || hasGas;
            boolean zPairUnsigned = (hasZ && zIsUnsigned) || (hasRz && rzIsUnsigned);
            boolean rxPairUnsigned = (hasRx && rxIsUnsigned) || (hasRy && ryIsUnsigned);

            if (!hasStandardTriggers && hasRx && hasRy && hasZ && hasRz) {
                if (rxPairUnsigned && !zPairUnsigned) {
                    this.useRxRyAsRightStick = false;
                    this.useZAsTriggers = false;
                    this.useRxRyAsTriggers = true;
                } else if (zPairUnsigned && !rxPairUnsigned) {
                    this.useRxRyAsRightStick = true;
                    this.useZAsTriggers = true;
                    this.useRxRyAsTriggers = false;
                } else if (vendorId == SONY_VENDOR_ID) {
                    // Older Android Sony DS4/DualSense layouts put R-stick on Z/RZ and triggers on RX/RY
                    this.useRxRyAsRightStick = false;
                    this.useZAsTriggers = false;
                    this.useRxRyAsTriggers = true;
                } else {
                    // Linux xpad / generic USB pads without LTRIGGER/RTRIGGER put R-stick on RX/RY and triggers on Z/RZ
                    this.useRxRyAsRightStick = true;
                    this.useZAsTriggers = true;
                    this.useRxRyAsTriggers = false;
                }
            } else if (!hasStandardTriggers && !hasZ && !hasRz && hasRx && hasRy) {
                this.useRxRyAsRightStick = true;
                this.useZAsTriggers = false;
                this.useRxRyAsTriggers = false;
            } else {
                this.useRxRyAsRightStick = !(hasZ || hasRz) && (hasRx || hasRy);
                this.useZAsTriggers = !hasStandardTriggers && hasRx && hasRy && zPairUnsigned;
                this.useRxRyAsTriggers = !hasStandardTriggers && hasZ && hasRz && rxPairUnsigned;
            }
        }
    }

    private static final class PadState {
        final DeviceCaps caps;
        int keyButtons = 0;
        int hatButtons = 0;
        boolean digitalLt = false;
        boolean digitalRt = false;
        float analogLt = 0f;
        float analogRt = 0f;
        boolean trigSeenL = false;
        boolean trigSeenR = false;
        float lx = 0f;
        float ly = 0f;
        float rx = 0f;
        float ry = 0f;

        PadState(DeviceCaps caps) {
            this.caps = caps;
        }
    }

    private final InputManager inputManager;
    private final Sink sink;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SparseArray<PadState> pads = new SparseArray<>();
    private final SparseArray<String> knownNames = new SparseArray<>();
    private boolean swapABXY = false;
    private boolean registered = false;

    public UniversalGamepadManager(Context context, Sink sink) {
        this.inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        this.sink = sink;
    }

    public void setSwapABXY(boolean swap) {
        if (this.swapABXY == swap) return;
        this.swapABXY = swap;
        emitMerged();
    }

    public void register() {
        if (inputManager == null || registered) return;
        registered = true;
        inputManager.registerInputDeviceListener(this, mainHandler);
        scanConnectedDevices();
    }

    public void unregister() {
        if (inputManager == null || !registered) return;
        registered = false;
        try {
            inputManager.unregisterInputDeviceListener(this);
        } catch (Throwable ignored) {}
    }

    public void resetAll() {
        pads.clear();
        emitMerged();
    }

    public List<String> getConnectedGamepadNames() {
        List<String> names = new ArrayList<>();
        if (inputManager == null) return names;
        int[] ids = inputManager.getInputDeviceIds();
        if (ids == null) return names;
        for (int id : ids) {
            InputDevice dev = InputDevice.getDevice(id);
            if (isRealGamepad(dev)) {
                String n = dev.getName();
                names.add((n != null && !n.trim().isEmpty()) ? n.trim() : "Controller");
            }
        }
        return names;
    }

    public String getPrimaryGamepadSummary() {
        List<String> names = getConnectedGamepadNames();
        if (names.isEmpty()) return null;
        if (names.size() == 1) return names.get(0);
        return names.get(0) + " (+" + (names.size() - 1) + ")";
    }

    private void scanConnectedDevices() {
        knownNames.clear();
        if (inputManager != null) {
            int[] ids = inputManager.getInputDeviceIds();
            if (ids != null) {
                for (int id : ids) {
                    InputDevice dev = InputDevice.getDevice(id);
                    if (isRealGamepad(dev)) {
                        String nm = (dev.getName() != null && !dev.getName().trim().isEmpty())
                                ? dev.getName().trim() : "Controller";
                        knownNames.put(id, nm);
                    }
                }
            }
        }
        if (sink != null) {
            sink.onDeviceListChanged(buildSummaryFromKnown(), null);
        }
    }

    private String buildSummaryFromKnown() {
        if (knownNames.size() == 0) return null;
        String first = knownNames.valueAt(0);
        return knownNames.size() == 1 ? first : (first + " (+" + (knownNames.size() - 1) + ")");
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        InputDevice dev = InputDevice.getDevice(deviceId);
        if (!isRealGamepad(dev)) return;
        String nm = (dev.getName() != null && !dev.getName().trim().isEmpty())
                ? dev.getName().trim() : "Controller";
        boolean isNew = knownNames.get(deviceId) == null;
        knownNames.put(deviceId, nm);
        if (sink != null) {
            sink.onDeviceListChanged(buildSummaryFromKnown(), isNew ? ("Controller connected: " + nm) : null);
        }
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        InputDevice dev = InputDevice.getDevice(deviceId);
        if (isRealGamepad(dev)) {
            String nm = (dev.getName() != null && !dev.getName().trim().isEmpty())
                    ? dev.getName().trim() : "Controller";
            knownNames.put(deviceId, nm);
            // Refresh device caps in case descriptor/mode updated
            PadState old = pads.get(deviceId);
            if (old != null) {
                pads.put(deviceId, new PadState(new DeviceCaps(dev)));
                emitMerged();
            }
            if (sink != null) sink.onDeviceListChanged(buildSummaryFromKnown(), null);
        } else {
            removeDevice(deviceId);
        }
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        removeDevice(deviceId);
    }

    private void removeDevice(int deviceId) {
        String oldName = knownNames.get(deviceId);
        knownNames.remove(deviceId);
        boolean hadState = pads.get(deviceId) != null;
        if (hadState) {
            pads.remove(deviceId);
            emitMerged();
        }
        if (oldName != null && sink != null) {
            sink.onDeviceListChanged(buildSummaryFromKnown(), "Controller disconnected: " + oldName);
        }
    }

    public static boolean isRealGamepad(InputDevice dev) {
        if (dev == null || dev.isVirtual()) return false;
        String name = dev.getName();
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            for (String skip : IGNORED_NAME_SUBSTRINGS) {
                if (lower.contains(skip)) return false;
            }
        }
        int sources = dev.getSources();
        boolean isGamepadSrc = (sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
        boolean isJoystickSrc = (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        if (!isGamepadSrc && !isJoystickSrc) return false;
        if (isGamepadSrc) return true;

        // Pure SOURCE_JOYSTICK: reject 3-axis accelerometers/sensors with no sticks/hats or buttons
        boolean hasStickOrHat =
                getRange(dev, MotionEvent.AXIS_X) != null
                        || getRange(dev, MotionEvent.AXIS_Y) != null
                        || getRange(dev, MotionEvent.AXIS_Z) != null
                        || getRange(dev, MotionEvent.AXIS_RZ) != null
                        || getRange(dev, MotionEvent.AXIS_RX) != null
                        || getRange(dev, MotionEvent.AXIS_RY) != null
                        || getRange(dev, MotionEvent.AXIS_HAT_X) != null
                        || getRange(dev, MotionEvent.AXIS_HAT_Y) != null;
        if (hasStickOrHat) {
            int rangeCount = dev.getMotionRanges() != null ? dev.getMotionRanges().size() : 0;
            if (rangeCount >= 2) return true;
        }
        try {
            boolean[] keys = dev.hasKeys(
                    KeyEvent.KEYCODE_BUTTON_A,
                    KeyEvent.KEYCODE_BUTTON_B,
                    KeyEvent.KEYCODE_BUTTON_1,
                    KeyEvent.KEYCODE_DPAD_UP);
            for (boolean k : keys) {
                if (k) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static InputDevice.MotionRange getRange(InputDevice dev, int axis) {
        if (dev == null) return null;
        InputDevice.MotionRange r = dev.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK);
        if (r == null) r = dev.getMotionRange(axis);
        return r;
    }

    private PadState getOrCreateState(InputDevice dev) {
        int id = dev.getId();
        PadState s = pads.get(id);
        if (s == null) {
            s = new PadState(new DeviceCaps(dev));
            pads.put(id, s);
            if (knownNames.get(id) == null) {
                knownNames.put(id, s.caps.name);
                if (sink != null) {
                    sink.onDeviceListChanged(buildSummaryFromKnown(), null);
                }
            }
        }
        return s;
    }

    public boolean handleKeyEvent(KeyEvent event) {
        if (event == null) return false;
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        int source = event.getSource();
        if ((source & (InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK | InputDevice.SOURCE_DPAD)) == 0) {
            return false;
        }
        InputDevice dev = event.getDevice();
        if (dev == null) dev = InputDevice.getDevice(event.getDeviceId());
        if (!isRealGamepad(dev)) return false;

        int keyCode = event.getKeyCode();
        // Leave Guide/Home and Volume keys to Android
        if (keyCode == KeyEvent.KEYCODE_HOME
                || keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
                || keyCode == KeyEvent.KEYCODE_POWER
                || keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            return false;
        }

        int bit = 0;
        boolean isTrigL = false;
        boolean isTrigR = false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_BUTTON_13: bit = DPAD_UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_BUTTON_14: bit = DPAD_DOWN; break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_BUTTON_15: bit = DPAD_LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_16: bit = DPAD_RIGHT; break;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_10: bit = START; break;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_BUTTON_9: bit = BACK; break;
            case KeyEvent.KEYCODE_BACK:
                // Only treat BACK as XInput Back on genuine hardware gamepads (prevents exit dialog on B/Select quirks)
                if ((source & (InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)) != 0) {
                    bit = BACK;
                } else {
                    return false;
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
            case KeyEvent.KEYCODE_BUTTON_11: bit = L3; break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_12: bit = R3; break;
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_5: bit = LB; break;
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_6: bit = RB; break;
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_7: isTrigL = true; break;
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_8: isTrigR = true; break;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_1:
            case KeyEvent.KEYCODE_DPAD_CENTER: bit = A; break;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_2: bit = B; break;
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_3: bit = X; break;
            case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_BUTTON_4: bit = Y; break;
            default:
                return false;
        }

        boolean down = (action == KeyEvent.ACTION_DOWN);
        PadState s = getOrCreateState(dev);
        if (event.getRepeatCount() == 0) {
            if (isTrigL) {
                s.digitalLt = down;
            } else if (isTrigR) {
                s.digitalRt = down;
            } else if (down) {
                s.keyButtons |= bit;
            } else {
                s.keyButtons &= ~bit;
            }
            if (down && sink != null) {
                sink.onGamepadActivity();
            }
            emitMerged();
        }
        return true;
    }

    public boolean handleMotionEvent(MotionEvent event) {
        if (event == null) return false;
        if (event.getAction() != MotionEvent.ACTION_MOVE) return false;
        if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) {
            return false;
        }
        InputDevice dev = event.getDevice();
        if (dev == null) dev = InputDevice.getDevice(event.getDeviceId());
        if (!isRealGamepad(dev)) return false;

        PadState s = getOrCreateState(dev);
        DeviceCaps c = s.caps;

        // Left stick (Android Y down-positive -> XInput Y up-positive)
        float rawLx = clamp(event.getAxisValue(MotionEvent.AXIS_X), -1f, 1f);
        float rawLy = clamp(-event.getAxisValue(MotionEvent.AXIS_Y), -1f, 1f);
        float[] lOut = applyRadialDeadzone(rawLx, rawLy, STICK_DEADZONE);
        s.lx = lOut[0];
        s.ly = lOut[1];

        // Right stick
        float rawRx = c.useRxRyAsRightStick
                ? clamp(event.getAxisValue(MotionEvent.AXIS_RX), -1f, 1f)
                : clamp(event.getAxisValue(MotionEvent.AXIS_Z), -1f, 1f);
        float rawRy = c.useRxRyAsRightStick
                ? clamp(-event.getAxisValue(MotionEvent.AXIS_RY), -1f, 1f)
                : clamp(-event.getAxisValue(MotionEvent.AXIS_RZ), -1f, 1f);
        float[] rOut = applyRadialDeadzone(rawRx, rawRy, STICK_DEADZONE);
        s.rx = rOut[0];
        s.ry = rOut[1];

        // D-pad Hat
        float hx = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        int hat = 0;
        if (hx < -0.5f) hat |= DPAD_LEFT;
        else if (hx > 0.5f) hat |= DPAD_RIGHT;
        if (hy < -0.5f) hat |= DPAD_UP;
        else if (hy > 0.5f) hat |= DPAD_DOWN;
        s.hatButtons = hat;

        // Triggers (standard Android axes first, then fallback signed/unsigned pairs with trig-seen guard)
        float lt = 0f;
        float rt = 0f;
        if (c.hasLTrigger) lt = Math.max(lt, normTrigger01(event.getAxisValue(MotionEvent.AXIS_LTRIGGER)));
        if (c.hasBrake) lt = Math.max(lt, normTrigger01(event.getAxisValue(MotionEvent.AXIS_BRAKE)));
        if (c.hasRTrigger) rt = Math.max(rt, normTrigger01(event.getAxisValue(MotionEvent.AXIS_RTRIGGER)));
        if (c.hasGas) rt = Math.max(rt, normTrigger01(event.getAxisValue(MotionEvent.AXIS_GAS)));

        if (c.useZAsTriggers) {
            float vz = event.getAxisValue(MotionEvent.AXIS_Z);
            float vrz = event.getAxisValue(MotionEvent.AXIS_RZ);
            if (Math.abs(vz) > 0.001f) s.trigSeenL = true;
            if (Math.abs(vrz) > 0.001f) s.trigSeenR = true;
            if (s.trigSeenL) lt = Math.max(lt, c.zIsUnsigned ? normTrigger01(vz) : normSignedTrigger(vz));
            if (s.trigSeenR) rt = Math.max(rt, c.rzIsUnsigned ? normTrigger01(vrz) : normSignedTrigger(vrz));
        } else if (c.useRxRyAsTriggers) {
            float vrx = event.getAxisValue(MotionEvent.AXIS_RX);
            float vry = event.getAxisValue(MotionEvent.AXIS_RY);
            if (Math.abs(vrx) > 0.001f) s.trigSeenL = true;
            if (Math.abs(vry) > 0.001f) s.trigSeenR = true;
            if (s.trigSeenL) lt = Math.max(lt, c.rxIsUnsigned ? normTrigger01(vrx) : normSignedTrigger(vrx));
            if (s.trigSeenR) rt = Math.max(rt, c.ryIsUnsigned ? normTrigger01(vry) : normSignedTrigger(vry));
        }
        s.analogLt = lt;
        s.analogRt = rt;

        if (sink != null) {
            float lMag = (float) Math.hypot(s.lx, s.ly);
            float rMag = (float) Math.hypot(s.rx, s.ry);
            if (lMag > ACTIVITY_STICK_THRESHOLD
                    || rMag > ACTIVITY_STICK_THRESHOLD
                    || s.hatButtons != 0
                    || lt > ACTIVITY_TRIGGER_THRESHOLD
                    || rt > ACTIVITY_TRIGGER_THRESHOLD) {
                sink.onGamepadActivity();
            }
        }
        emitMerged();
        return true;
    }

    private void emitMerged() {
        int mergedButtons = 0;
        float mergedLt = 0f;
        float mergedRt = 0f;
        float mergedLx = 0f, mergedLy = 0f, bestLMag = 0f;
        float mergedRx = 0f, mergedRy = 0f, bestRMag = 0f;

        for (int i = 0; i < pads.size(); i++) {
            PadState s = pads.valueAt(i);
            mergedButtons |= (s.keyButtons | s.hatButtons);
            float slt = Math.max(s.analogLt, s.digitalLt ? 1f : 0f);
            float srt = Math.max(s.analogRt, s.digitalRt ? 1f : 0f);
            if (slt > mergedLt) mergedLt = slt;
            if (srt > mergedRt) mergedRt = srt;
            float lMag = (float) Math.hypot(s.lx, s.ly);
            if (lMag > bestLMag) {
                bestLMag = lMag;
                mergedLx = s.lx;
                mergedLy = s.ly;
            }
            float rMag = (float) Math.hypot(s.rx, s.ry);
            if (rMag > bestRMag) {
                bestRMag = rMag;
                mergedRx = s.rx;
                mergedRy = s.ry;
            }
        }

        if (swapABXY) {
            mergedButtons = (mergedButtons & 0x0FFF)
                    | ((mergedButtons & A) << 1) | ((mergedButtons & B) >> 1)
                    | ((mergedButtons & X) << 1) | ((mergedButtons & Y) >> 1);
        }

        if (sink != null) {
            sink.onState(mergedButtons, mergedLt, mergedRt, mergedLx, mergedLy, mergedRx, mergedRy);
        }
    }

    private static float[] applyRadialDeadzone(float x, float y, float dz) {
        float mag = (float) Math.hypot(x, y);
        if (mag <= dz) return new float[]{0f, 0f};
        float scaled = clamp((mag - dz) / (1f - dz), 0f, 1f);
        float k = scaled / mag;
        return new float[]{clamp(x * k, -1f, 1f), clamp(y * k, -1f, 1f)};
    }

    private static float normTrigger01(float v) {
        if (v <= 0.02f) return 0f;
        if (v >= 0.98f) return 1f;
        return clamp(v, 0f, 1f);
    }

    private static float normSignedTrigger(float v) {
        return normTrigger01((v + 1f) * 0.5f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
