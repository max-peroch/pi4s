package pi4s.i2c

import cats.effect.IO
import pi4s.HardwareError
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import pi4s.linux.uapi.I2cDev
import scodec.bits.ByteVector

private[i2c] final class LinuxI2cDevice(val address: I2cAddress, bus: Int)
    extends I2C[IO] {

  def write(bytes: ByteVector): IO[Unit] =
    transfer(bytes, 0).void

  def read(length: Int): IO[ByteVector] =
    transfer(ByteVector.empty, length)

  def writeRead(bytes: ByteVector, readLength: Int): IO[ByteVector] =
    transfer(bytes, readLength)

  /** A write, a read, or both with a repeated start between them: an empty
    * write or a read of zero bytes is no message.
    */
  private def transfer(out: ByteVector, readLength: Int): IO[ByteVector] =
    if (
      out.size > I2cDev.MaxLength || readLength < 0 || readLength > I2cDev.MaxLength
    )
      IO.raiseError(
        HardwareError.InvalidArgument(
          s"An I2C message is at most ${I2cDev.MaxLength} bytes: wrote ${out.size}, read $readLength"
        )
      )
    else if (out.isEmpty && readLength == 0)
      IO.pure(ByteVector.empty)
    else
      Kernel
        .blocking(
          "ioctl(I2C_RDWR)",
          Syscalls.i2cTransfer(bus, address.value, out.toArray, readLength)
        )
        .map(ByteVector.view)
}
