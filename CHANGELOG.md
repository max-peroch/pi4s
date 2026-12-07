# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- `pi4s-core`: the algebras `DigitalOutput`, `DigitalInput` (with `edges`),
  `I2C`, `Spi` and `Pwm`; the acquisition traits `Gpio`, `I2cAccess`,
  `SpiAccess`, `PwmAccess` and `Pi`; opaque types with smart constructors for
  pins, buses, addresses and duty cycles; `HardwareError`.
- `pi4s`: the Linux backends for the JVM (FFM, Java 22 or later) and Scala
  Native, for GPIO (the kernel's GPIO v2 character device), I2C (`i2c-dev`),
  SPI (`spidev`) and PWM (sysfs), and `LinuxPi` to use them together.
  `LinuxGpio.detect` finds the header's GPIO chip by its label, on a Pi 4 and a
  Pi 5.
- `pi4s`: the same backends for Scala.js on Node.js, through [koffi](https://koffi.dev), a C
  FFI with prebuilt binaries. A browser has no GPIO and no FFI, so it uses the mocks, or a
  remote backend that is not written yet.
- `pi4s-mock`: `MockDigitalOutput`, `MockDigitalInput`, `MockI2C`, `MockSpi` and
  `MockPwm`, on all three platforms.
- `pi4s-drivers`: the TSL2561 light sensor and the MMA8451 accelerometer.
- `scripts/gpio-layout`: programs that print the kernel's struct layouts and
  ioctl numbers from its own headers, and `verify.sh` to compare them with what
  the tests pin.
- `pi4s-otel4s`: `OtelPi`, which wraps any `Pi` to record a span per call and duration, failure and edge metrics with otel4s. The bytes sent to or read from a device are not recorded.
- `pi4s-smoketest`: a program to run on a Pi with a few jumpers and a sensor board, that checks GPIO, edges, PWM, I2C and SPI on each backend. Not published.

Not yet tested on a Raspberry Pi.
