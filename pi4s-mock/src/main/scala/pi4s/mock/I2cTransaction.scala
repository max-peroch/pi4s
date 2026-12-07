package pi4s.mock

import scodec.bits.ByteVector

/** What was asked of a [[MockI2C]], in the order it was asked. */
enum I2cTransaction {
  case Write(bytes: ByteVector)
  case Read(length: Int)
  case WriteRead(bytes: ByteVector, readLength: Int)
}
