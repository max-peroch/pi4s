package pi4s.spi

import scodec.bits.ByteVector

/** One device on an SPI bus. */
trait Spi[F[_]] {

  /** Full duplex: clocks `out` out and returns the bytes clocked in, as many as
    * `out`.
    */
  def transfer(out: ByteVector): F[ByteVector]
}
