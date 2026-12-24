# The USB library's two native files, rebuilt for 16 KB memory pages

`errno.c`, `usb.c` and `log.h` are copied unchanged (but for the path of one include) from
[libaums](https://github.com/magnusja/libaums) 0.10.0, Apache Licence 2.0. The library's own release ships
`liberrno-lib.so` and `libusb-lib.so` laid out for 4 KB pages; on a phone with 16 KB pages Android warns about
them (audit of 24 December 2026, P1).

`bash tools/usb16k/build.sh` builds both for the two 64-bit kinds of phone with the Android NDK and puts them in
`app/src/main/jniLibs`, where they take the place of the library's own. The 32-bit ones stay as shipped: 16 KB
pages exist on 64-bit only. Run it again only if libaums is updated and these files changed there.
