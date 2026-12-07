package pi4s.i2c

import scodec.bits.ByteVector

/** One device on an I2C bus. */
trait I2C[F[_]] {
  def address: I2cAddress
  def write(bytes: ByteVector): F[Unit]
  def read(length: Int): F[ByteVector]

  /** Write, then read after a repeated start, with no stop in between. */
  def writeRead(bytes: ByteVector, readLength: Int): F[ByteVector]
}
