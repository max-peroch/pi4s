package pi4s.drivers.tsl2561

import scodec.Codec
import scodec.bits.{BitVector, ByteVector}
import scodec.codecs.*

/** The sensor's registers, as the datasheet has them. Every access starts with
  * a command byte: bit 7 is set, bit 5 asks for a word (two bytes, low first),
  * and bits 3-0 are the register.
  */
private[tsl2561] object Registers {

  private val CommandBit = 0x80
  private val WordBit    = 0x20

  private val Control = 0x0
  private val Timing  = 0x1
  private val Data0   = 0xc
  private val Data1   = 0xe

  private val PowerOn  = 0x03
  private val PowerOff = 0x00

  /** The command byte of a register read or written one byte at a time. */
  private def byteCommand(register: Int): Byte = (CommandBit | register).toByte

  /** The command byte of a register read as a word. */
  private def wordCommand(register: Int): Byte =
    (CommandBit | WordBit | register).toByte

  val powerOn: ByteVector  = ByteVector(byteCommand(Control), PowerOn.toByte)
  val powerOff: ByteVector = ByteVector(byteCommand(Control), PowerOff.toByte)

  val broadbandCommand: ByteVector = ByteVector(wordCommand(Data0))
  val infraredCommand: ByteVector  = ByteVector(wordCommand(Data1))

  /** A channel's count: 16 bits, low byte first. */
  val channel: Codec[Int] = uint16L

  private val gain: Codec[Gain] =
    mappedEnum(uint(1), Gain.X1 -> 0, Gain.X16 -> 1)

  private val integration: Codec[IntegrationTime] =
    mappedEnum(
      uint(2),
      IntegrationTime.Ms14  -> 0,
      IntegrationTime.Ms101 -> 1,
      IntegrationTime.Ms402 -> 2
    )

  /** The timing register: bits 7-5 reserved, bit 4 the gain, bits 3-2 the
    * manual start and a reserved bit (both zero), bits 1-0 the integration
    * time.
    */
  val timing: Codec[(Gain, IntegrationTime)] =
    constant(BitVector.low(3)) ~> (gain :: (constant(
      BitVector.low(2)
    ) ~> integration))

  def timingWrite(
      gain: Gain,
      integration: IntegrationTime
  ): Either[String, ByteVector] =
    timing
      .encode((gain, integration))
      .toEither
      .left
      .map(_.messageWithContext)
      .map(bits => ByteVector(byteCommand(Timing)) ++ bits.bytes)
}
