package pi4s.spi

import cats.effect.Resource

/** The SPI buses. Each device is a `Resource`: the bus is released when the
  * scope ends, on error and on cancellation.
  */
trait SpiAccess[F[_]] {
  def spi(
      bus: SpiBus,
      chipSelect: ChipSelect,
      config: SpiConfig
  ): Resource[F, Spi[F]]
}
