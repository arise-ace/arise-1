/*
 * uinput_helper — creates a virtual Xbox-360-layout gamepad through /dev/uinput.
 *
 * This is the only way for an app to present a *real* gamepad (an InputDevice with
 * SOURCE_GAMEPAD | SOURCE_JOYSTICK) to every other app on Android, and it needs root:
 * /dev/uinput is not accessible to normal app or shell (ADB) users.
 *
 * The app starts it with `su -c <nativeLibraryDir>/libuinputhelper.so` and streams
 * line-based commands on stdin:
 *     a <abs_code> <value>     set an absolute axis
 *     k <key_code> <0|1>       press / release a key
 *     s                        EV_SYN / SYN_REPORT (commit the frame)
 *     q                        destroy the device and exit
 * It prints "READY" once the device exists, or "ERR <message>" and exits non-zero.
 *
 * Vendor/product 045e:028e (Xbox 360 pad) is used on purpose: Android ships the key layout
 * Vendor_045e_Product_028e.kl, so games get the standard gamepad mapping
 * (A/B/X/Y, L1/R1, analog L2/R2, two sticks, hat D-pad, Start/Back/Mode, thumb clicks).
 */
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

static int fd = -1;

static int emit(int type, int code, int value) {
    struct input_event ev;
    memset(&ev, 0, sizeof(ev));
    ev.type = (unsigned short)type;
    ev.code = (unsigned short)code;
    ev.value = value;
    return write(fd, &ev, sizeof(ev)) == (ssize_t)sizeof(ev) ? 0 : -1;
}

static void set_abs(struct uinput_user_dev *d, int code, int min, int max, int fuzz, int flat) {
    ioctl(fd, UI_SET_ABSBIT, code);
    d->absmin[code] = min;
    d->absmax[code] = max;
    d->absfuzz[code] = fuzz;
    d->absflat[code] = flat;
}

int main(void) {
    setvbuf(stdout, NULL, _IONBF, 0);
    fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) fd = open("/dev/input/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        printf("ERR cannot open /dev/uinput: %s\n", strerror(errno));
        return 2;
    }

    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    ioctl(fd, UI_SET_EVBIT, EV_SYN);

    static const int keys[] = {BTN_A, BTN_B, BTN_X, BTN_Y, BTN_TL, BTN_TR, BTN_TL2, BTN_TR2,
                               BTN_SELECT, BTN_START, BTN_MODE, BTN_THUMBL, BTN_THUMBR};
    for (size_t i = 0; i < sizeof(keys) / sizeof(keys[0]); i++) ioctl(fd, UI_SET_KEYBIT, keys[i]);

    struct uinput_user_dev d;
    memset(&d, 0, sizeof(d));
    snprintf(d.name, UINPUT_MAX_NAME_SIZE, "RC-N1 Virtual Gamepad");
    d.id.bustype = BUS_USB;
    d.id.vendor = 0x045e;
    d.id.product = 0x028e;
    d.id.version = 0x0110;

    set_abs(&d, ABS_X, -32768, 32767, 16, 128);
    set_abs(&d, ABS_Y, -32768, 32767, 16, 128);
    set_abs(&d, ABS_RX, -32768, 32767, 16, 128);
    set_abs(&d, ABS_RY, -32768, 32767, 16, 128);
    set_abs(&d, ABS_Z, 0, 255, 0, 0);
    set_abs(&d, ABS_RZ, 0, 255, 0, 0);
    set_abs(&d, ABS_HAT0X, -1, 1, 0, 0);
    set_abs(&d, ABS_HAT0Y, -1, 1, 0, 0);

    if (write(fd, &d, sizeof(d)) != (ssize_t)sizeof(d)) {
        printf("ERR uinput setup write failed: %s\n", strerror(errno));
        return 3;
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        printf("ERR UI_DEV_CREATE failed: %s\n", strerror(errno));
        return 4;
    }
    printf("READY\n");

    char line[128];
    while (fgets(line, sizeof(line), stdin)) {
        char cmd = 0;
        int code = 0, value = 0;
        int n = sscanf(line, " %c %d %d", &cmd, &code, &value);
        if (n < 1) continue;
        if (cmd == 'a' && n == 3) emit(EV_ABS, code, value);
        else if (cmd == 'k' && n == 3) emit(EV_KEY, code, value ? 1 : 0);
        else if (cmd == 's') emit(EV_SYN, SYN_REPORT, 0);
        else if (cmd == 'q') break;
    }

    ioctl(fd, UI_DEV_DESTROY);
    close(fd);
    return 0;
}
