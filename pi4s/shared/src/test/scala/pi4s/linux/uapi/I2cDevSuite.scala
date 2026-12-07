package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}
import munit.FunSuite

/** The numbers below are what `scripts/gpio-layout/i2c-check.c` prints against
  * the kernel's `linux/i2c.h` and `linux/i2c-dev.h`.
  */
class I2cDevSuite extends FunSuite {

  private def wrap(bytes: Array[Byte]): ByteBuffer =
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

  test("the sizes, offsets and limits are the kernel's") {
    assertEquals(I2cDev.Rdwr, 1799L)
    assertEquals(I2cDev.MessageSize, 16)
    assertEquals(I2cDev.MessageBufferOffset, 8)
    assertEquals(I2cDev.DataSize, 16)
    assertEquals(I2cDev.DataCountOffset, 8)
    assertEquals(I2cDev.MaxMessages, 42)
  }

  test("a write message has the address, no flag and the length") {
    val message = wrap(I2cDev.message(0x39, read = false, length = 3))
    assertEquals(message.getShort(0).toInt, 0x39)
    assertEquals(message.getShort(2).toInt, 0)
    assertEquals(message.getShort(4).toInt, 3)
  }

  test("a read message has the read flag") {
    assertEquals(
      wrap(I2cDev.message(0x39, read = true, length = 2)).getShort(2).toInt,
      1
    )
  }

  test("a length up to 65535 survives the 16 bits") {
    assertEquals(
      wrap(I2cDev.message(0x39, read = true, length = 0xffff))
        .getShort(4) & 0xffff,
      0xffff
    )
  }

  test("the data has the number of messages") {
    assertEquals(wrap(I2cDev.data(2)).getInt(8), 2)
  }
}
