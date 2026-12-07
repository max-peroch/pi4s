package pi4s.i2c

import cats.effect.{IO, Resource}
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls

/** The I2C buses, through the kernel's `i2c-dev` character devices
  * (`/dev/i2c-N`): with Scala Native's `extern` calls on Scala Native, and with
  * FFM on the JVM. The bus must be enabled (`dtparam=i2c_arm=on`) and the user
  * in the `i2c` group.
  */
object LinuxI2c extends I2cAccess[IO] {

  def i2c(bus: I2cBus, address: I2cAddress): Resource[IO, I2C[IO]] =
    Resource
      .make(Kernel.blocking("open", Syscalls.open(s"/dev/i2c-${bus.number}")))(
        fd => Kernel.blocking("close", Syscalls.close(fd))
      )
      .map(new LinuxI2cDevice(address, _))
}
