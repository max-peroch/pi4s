package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}
import java.nio.charset.StandardCharsets
import pi4s.gpio.{Bias, Edge, Level}

/** The kernel's GPIO v2 character-device interface (`linux/gpio.h`), as bytes.
  *
  * The structs are built and read at the offsets of a 64-bit Linux,
  * little-endian (every Raspberry Pi): a wrong offset fails silently, so the
  * sizes, offsets, flags and ioctl numbers are pinned in `GpioV2Suite` to the
  * values `scripts/gpio-layout/check.c` prints against the kernel's header.
  * This object touches no system call: the JVM (FFM) and Scala Native backends
  * share it.
  */
private[pi4s] object GpioV2 {

  // struct gpiochip_info { char name[32]; char label[32]; __u32 lines; }
  val ChipInfoSize: Int = 68

  // struct gpio_v2_line_request, with its gpio_v2_line_config and 10 attributes of 24 bytes
  val LineRequestSize: Int = 592

  // struct gpio_v2_line_values { __aligned_u64 bits; __aligned_u64 mask; }
  val LineValuesSize: Int = 16

  // struct gpio_v2_line_event
  val LineEventSize: Int = 48

  private val NameSize          = 32
  private val ConfigOffset      = 288
  private val AttributesOffset  = ConfigOffset + 32
  private val NumLinesOffset    = 560
  private val FdOffset          = 588
  private val FlagInput         = 1L << 2
  private val FlagOutput        = 1L << 3
  private val FlagEdgeRising    = 1L << 4
  private val FlagEdgeFalling   = 1L << 5
  private val FlagBiasPullUp    = 1L << 8
  private val FlagBiasPullDown  = 1L << 9
  private val FlagBiasDisabled  = 1L << 10
  private val AttrIdOutputValue = 2
  private val EventRisingEdge   = 1
  private val EventFallingEdge  = 2

  // _IOC(dir, 0xB4, nr, size): the direction in bits 30-31, the size in 16-29, the type in 8-15
  private def ioctl(direction: Int, number: Int, size: Int): Long =
    (direction.toLong << 30) | (size.toLong << 16) | (0xb4L << 8) | number.toLong

  private val Read      = 2
  private val ReadWrite = 3

  val GetChipInfo: Long = ioctl(Read, 0x01, ChipInfoSize)
  val GetLine: Long     = ioctl(ReadWrite, 0x07, LineRequestSize)
  val GetValues: Long   = ioctl(ReadWrite, 0x0e, LineValuesSize)
  val SetValues: Long   = ioctl(ReadWrite, 0x0f, LineValuesSize)

  /** A request for the line at `offset`, to give to `GetLine` on the chip's
    * descriptor.
    */
  def lineRequest(
      offset: Int,
      consumer: String,
      mode: LineMode
  ): Array[Byte] = {
    val request = buffer(LineRequestSize)
    request.putInt(0, offset)
    putCString(request, 256, NameSize, consumer)
    request.putInt(NumLinesOffset, 1)
    mode match {
      case LineMode.Output(initial) =>
        request.putLong(ConfigOffset, FlagOutput)
        request.putInt(ConfigOffset + 8, 1)
        request.putInt(AttributesOffset, AttrIdOutputValue)
        request.putLong(
          AttributesOffset + 8,
          if (initial == Level.High) 1L else 0L
        )
        request.putLong(AttributesOffset + 16, 1L)
      case LineMode.Input(bias) =>
        request.putLong(
          ConfigOffset,
          FlagInput | FlagEdgeRising | FlagEdgeFalling | biasFlag(bias)
        )
    }
    request.array()
  }

  /** The descriptor of the line, which the kernel writes into the request. */
  def requestedFd(request: Array[Byte]): Int = wrap(request).getInt(FdOffset)

  /** The values to give to `SetValues`: the line's bit set from `level`. */
  def valuesFrom(level: Level): Array[Byte] = {
    val values = buffer(LineValuesSize)
    values.putLong(0, if (level == Level.High) 1L else 0L)
    values.putLong(8, 1L)
    values.array()
  }

  /** The values to give to `GetValues`: the line's bit asked for. */
  def valuesRequest: Array[Byte] = valuesFrom(Level.Low)

  def levelFrom(values: Array[Byte]): Level =
    if ((wrap(values).getLong(0) & 1L) != 0L) Level.High else Level.Low

  def chipInfo(bytes: Array[Byte]): ChipInfo = {
    val info = wrap(bytes)
    ChipInfo(
      cString(info, 0, NameSize),
      cString(info, NameSize, NameSize),
      info.getInt(64)
    )
  }

  def event(bytes: Array[Byte]): Either[String, Edge] =
    wrap(bytes).getInt(8) match {
      case EventRisingEdge  => Right(Edge.Rising)
      case EventFallingEdge => Right(Edge.Falling)
      case other            => Left(s"Unknown line event id: $other")
    }

  private def biasFlag(bias: Bias): Long = bias match {
    case Bias.PullUp   => FlagBiasPullUp
    case Bias.PullDown => FlagBiasPullDown
    case Bias.Disabled => FlagBiasDisabled
  }

  private def buffer(size: Int): ByteBuffer = wrap(new Array[Byte](size))

  private def wrap(bytes: Array[Byte]): ByteBuffer =
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

  /** `text` as a NUL-terminated string in `size` bytes: cut to leave room for
    * the NUL.
    */
  private def putCString(
      buffer: ByteBuffer,
      offset: Int,
      size: Int,
      text: String
  ): Unit = {
    val encoded = text.getBytes(StandardCharsets.UTF_8)
    // Through the backing array: the bulk absolute `put` is JDK 13, and Scala.js has not got it
    System.arraycopy(
      encoded,
      0,
      buffer.array(),
      buffer.arrayOffset() + offset,
      Math.min(encoded.length, size - 1)
    )
  }

  private def cString(buffer: ByteBuffer, offset: Int, size: Int): String = {
    val bytes = new Array[Byte](size)
    System.arraycopy(
      buffer.array(),
      buffer.arrayOffset() + offset,
      bytes,
      0,
      size
    )
    val length = bytes.indexOf(0.toByte) match {
      case -1    => size
      case index => index
    }
    new String(bytes, 0, length, StandardCharsets.UTF_8)
  }
}
