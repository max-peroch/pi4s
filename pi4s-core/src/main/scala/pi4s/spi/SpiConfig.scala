package pi4s.spi

/** The mode and top speed of an SPI device. A speed is positive: the only way
  * to make one is [[SpiConfig.apply]], which checks it.
  */
final class SpiConfig private (val mode: SpiMode, val maxSpeedHz: Int) {

  override def equals(other: Any): Boolean = other match {
    case that: SpiConfig => mode == that.mode && maxSpeedHz == that.maxSpeedHz
    case _               => false
  }

  override def hashCode: Int = (mode, maxSpeedHz).##

  override def toString: String = s"SpiConfig($mode, $maxSpeedHz)"
}

object SpiConfig {

  def apply(mode: SpiMode, maxSpeedHz: Int): Either[String, SpiConfig] =
    if (maxSpeedHz > 0) Right(new SpiConfig(mode, maxSpeedHz))
    else Left(s"An SPI speed is positive: $maxSpeedHz Hz")
}
