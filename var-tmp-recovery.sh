#!/bin/sh
# Recreate the /var/tmp symlinks after a wipe (all real data lives in /home/user).
# See ENV-SETUP.md "6th wipe" addendum.
mkdir -p /home/user/earena-build
ln -sfn /home/user/.toolchain /var/tmp/toolchain
ln -sfn /home/user/.gradle /var/tmp/gradle-home
ln -sfn /home/user/.android-sdk /var/tmp/android-sdk
ln -sfn /home/user/.robolectric-deps /var/tmp/robolectric-deps
ln -sfn /home/user/earena-build /var/tmp/earena-build
echo "var/tmp links restored:"
ls -la /var/tmp/ | grep -E "toolchain|gradle-home|android-sdk|robolectric|earena"
