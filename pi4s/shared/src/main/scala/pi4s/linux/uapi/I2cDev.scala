package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}

/** The kernel's `i2c-dev` interface (`linux/i2c-dev.h`, `linux/i2c.h`): the
  * `I2C_RDWR` ioctl takes a struct that points to messages, which point to
  * buffers. The pointers are written by each platform, where it has the memory;
  * this object has the rest, as bytes.
  *
  * The offsets are those of a 64-bit Linux, little-endian, pinned in
  * `I2cDevSuite` to the values `scripts/gpio-layout/i2c-check.c` prints against
  * the kernel's header.
  */
private[pi4s] object I2cDev {

  /** `I2C_RDWR`: a transfer of several messages, with a repeated start between
    * them.
    */
  val Rdwr: Long = 0x0707L

  // struct i2c_msg { __u16 addr; __u16 flags; __u16 len; __u8 *buf; }
  val MessageSize: Int         = 16
  val MessageBufferOffset: Int = 8
  // struct i2c_rdwr_ioctl_data { struct i2c_msg *msgs; __u32 nmsgs; }
  val DataSize: Int           = 16
  val DataMessagesOffset: Int = 0
  val DataCountOffset: Int    = 8

  /** The most bytes of a message: its length is a `__u16`. */
  val MaxLength: Int = 0xffff

  /** The most messages of a transfer. */
  val MaxMessages: Int = 42

  private val FlagRead: Int = 0x0001

  /** A message to or from the device at `address`, its buffer pointer still to
    * be set.
    */
  def message(address: Int, read: Boolean, length: Int): Array[Byte] = {
    val bytes   = new Array[Byte](MessageSize)
    val message = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    message.putShort(0, address.toShort)
    message.putShort(2, (if (read) FlagRead else 0).toShort)
    message.putShort(4, length.toShort)
    bytes
  }

  /** The struct for `count` messages, its pointer still to be set. */
  def data(count: Int): Array[Byte] = {
    val bytes = new Array[Byte](DataSize)
    ByteBuffer
      .wrap(bytes)
      .order(ByteOrder.LITTLE_ENDIAN)
      .putInt(DataCountOffset, count)
    bytes
  }
}
