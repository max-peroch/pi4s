package pi4s.drivers.mma8451

import scodec.Codec
import scodec.bits.{BitVector, ByteVector}
import scodec.codecs.*

/** The sensor's registers, as the datasheet has them. A register is read by
  * writing its number and reading back, and written by writing its number and
  * the value.
  */
private[mma8451] object Registers {

  private val OutXMsb  = 0x01
  private val WhoAmI   = 0x0d
  private val XyzData  = 0x0e
  private val CtrlReg1 = 0x2a
  private val CtrlReg2 = 0x2b

  /** What `WHO_AM_I` holds on an MMA8451: the MMA8452 and MMA8453, which have
    * fewer bits, hold other values.
    */
  val ExpectedWhoAmI: Int = 0x1a

  /** The bit of `CTRL_REG2` that is set while the sensor resets. */
  val ResetBit: Int = 0x40

  val whoAmI: ByteVector   = ByteVector(WhoAmI)
  val ctrlReg2: ByteVector = ByteVector(CtrlReg2)
  val reset: ByteVector    = ByteVector(CtrlReg2, ResetBit)

  /** `CTRL_REG1` with the active bit clear: the sensor in standby, where it can
    * be configured.
    */
  val standby: ByteVector = ByteVector(CtrlReg1, 0x00)

  /** The six bytes from the X axis' most significant byte: the three axes, most
    * significant byte first. The register address increments with each byte
    * read.
    */
  val data: ByteVector = ByteVector(OutXMsb)

  private val dataRate: Codec[DataRate] = mappedEnum(
    uint(3),
    DataRate.Hz800  -> 0,
    DataRate.Hz400  -> 1,
    DataRate.Hz200  -> 2,
    DataRate.Hz100  -> 3,
    DataRate.Hz50   -> 4,
    DataRate.Hz12_5 -> 5,
    DataRate.Hz6_25 -> 6,
    DataRate.Hz1_56 -> 7
  )

  private val oversampling: Codec[Oversampling] = mappedEnum(
    uint(2),
    Oversampling.Normal           -> 0,
    Oversampling.LowNoiseLowPower -> 1,
    Oversampling.HighResolution   -> 2,
    Oversampling.LowPower         -> 3
  )

  private val fullScale: Codec[FullScale] = mappedEnum(
    uint(2),
    FullScale.G2 -> 0,
    FullScale.G4 -> 1,
    FullScale.G8 -> 2
  )

  /** `XYZ_DATA_CFG`: bits 7-2 are the high-pass filter, off, and reserved; bits
    * 1-0 the range.
    */
  val xyzDataCfg: Codec[FullScale] = constant(BitVector.low(6)) ~> fullScale

  /** `CTRL_REG2`: bits 7-2 are the self-test, the reset, the sleep modes and
    * the sleep enable, all off; bits 1-0 the oversampling.
    */
  val ctrlReg2Mode: Codec[Oversampling] =
    constant(BitVector.low(6)) ~> oversampling

  /** `CTRL_REG1`: bits 7-6 the sleep rate, bits 5-3 the data rate, bits 2-1 the
    * low noise and fast read modes (off), bit 0 active.
    */
  val ctrlReg1: Codec[(DataRate, Boolean)] =
    constant(BitVector.low(2)) ~> (dataRate :: (constant(
      BitVector.low(2)
    ) ~> bool(1)))

  def xyzDataCfgWrite(range: FullScale): Either[String, ByteVector] =
    write(XyzData, xyzDataCfg, range)

  def ctrlReg2Write(mode: Oversampling): Either[String, ByteVector] =
    write(CtrlReg2, ctrlReg2Mode, mode)

  def ctrlReg1Write(
      rate: DataRate,
      active: Boolean
  ): Either[String, ByteVector] =
    write(CtrlReg1, ctrlReg1, (rate, active))

  /** A sample: 14 bits, signed, in the top of two bytes; the low two bits are
    * not data.
    */
  private val sample: Codec[Int] = int(14) <~ ignore(2)

  val acceleration: Codec[RawAcceleration] =
    (sample :: (sample :: sample)).xmap(
      { case (x, y, z) => RawAcceleration(x, y, z) },
      raw => (raw.x, raw.y, raw.z)
    )

  private def write[A](
      register: Int,
      codec: Codec[A],
      value: A
  ): Either[String, ByteVector] =
    codec
      .encode(value)
      .toEither
      .left
      .map(_.messageWithContext)
      .map(bits => ByteVector(register) ++ bits.bytes)
}
