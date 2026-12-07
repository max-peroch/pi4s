package pi4s.spi

import cats.effect.IO
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import scodec.bits.ByteVector

private[spi] final class LinuxSpiDevice(fd: Int) extends Spi[IO] {

  def transfer(out: ByteVector): IO[ByteVector] =
    if (out.isEmpty) IO.pure(ByteVector.empty)
    else
      Kernel
        .blocking(
          "ioctl(SPI_IOC_MESSAGE)",
          Syscalls.spiTransfer(fd, out.toArray)
        )
        .map(ByteVector.view)
}
