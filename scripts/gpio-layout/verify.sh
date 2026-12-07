#!/bin/sh
# Compiles each layout check against the kernel's own headers and compares what it prints with
# the numbers the suites pin (`*.expected`). Run on Linux, where `linux/gpio.h` and the others are.
#
#   CC=gcc ./verify.sh
#
# To check a header that is not the system's, add `CFLAGS="-I/path/to/include"`.
set -eu
cd "$(dirname "$0")"
CC="${CC:-cc}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
status=0
for check in check i2c-check spi-check; do
  # shellcheck disable=SC2086
  "$CC" ${CFLAGS:-} "$check.c" -o "$work/$check"
  "$work/$check" > "$work/$check.out"
  if diff -u "$check.expected" "$work/$check.out"; then
    echo "ok   $check"
  else
    echo "FAIL $check: the kernel's layout is not the one the code assumes" >&2
    status=1
  fi
done
exit $status
