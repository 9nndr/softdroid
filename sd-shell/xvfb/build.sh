#!/bin/sh -e
# Jalankan di dalam Alpine 3.23. Belum diuji.
V=21.1.23
apk add build-base meson xorgproto xtrans pixman-dev libxfont2-dev libxkbfile-dev libxau-dev libxdmcp-dev libxcvt-dev font-util-dev nettle-dev libx11-dev
wget https://www.x.org/releases/individual/xserver/xorg-server-$V.tar.xz
tar xf xorg-server-$V.tar.xz && cd xorg-server-$V
meson setup build -Dxvfb=true -Dxorg=false -Dxnest=false -Dxephyr=false \
  -Dglx=false -Dglamor=false -Ddri1=false -Ddri2=false -Ddri3=false \
  -Dxkb_dir=/usr/share/X11/xkb -Dxkb_bin_dir=/usr/bin
ninja -C build hw/vfb/Xvfb
