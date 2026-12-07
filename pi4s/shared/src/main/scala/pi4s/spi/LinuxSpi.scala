package pi4s.spi

import cats.effect.{IO, Resource}
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import pi4s.linux.uapi.SpiDev

/** The SPI buses, through the kernel's `spidev` character devices
  * (`/dev/spidevX.Y`): with Scala Native's `extern` calls on Scala Native, and
  * with FFM on the JVM. The bus must be enabled (`dtparam=spi=on`) and the user
  * in the `spi` group.
  */
object LinuxSpi extends SpiAccess[IO] {

  def spi(
      bus: SpiBus,
      chipSelect: ChipSelect,
      config: SpiConfig
  ): Resource[IO, Spi[IO]] =
    Resource
      .make(
        Kernel.blocking(
          "open",
          Syscalls.open(s"/dev/spidev${bus.number}.${chipSelect.number}")
        )
      )(fd => Kernel.blocking("close", Syscalls.close(fd)))
      .evalTap(configure(_, config))
      .map(new LinuxSpiDevice(_))

  private def configure(fd: Int, config: SpiConfig): IO[Unit] =
    for {
      _ <- ioctl(
        fd,
        "SPI_IOC_WR_MODE",
        SpiDev.WriteMode,
        Array(SpiDev.modeBits(config.mode))
      )
      _ <- ioctl(
        fd,
        "SPI_IOC_WR_BITS_PER_WORD",
        SpiDev.WriteBitsPerWord,
        Array(SpiDev.BitsPerWord)
      )
      _ <- ioctl(
        fd,
        "SPI_IOC_WR_MAX_SPEED_HZ",
        SpiDev.WriteMaxSpeedHz,
        SpiDev.speedBytes(config.maxSpeedHz)
      )
    } yield ()

  private def ioctl(
      fd: Int,
      name: String,
      request: Long,
      argument: Array[Byte]
  ): IO[Unit] =
    Kernel.call(s"ioctl($name)", Syscalls.ioctl(fd, request, argument)).void
}
