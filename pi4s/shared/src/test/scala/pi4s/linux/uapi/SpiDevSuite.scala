package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}
import munit.FunSuite
import pi4s.spi.SpiMode

/** The numbers below are what `scripts/gpio-layout/spi-check.c` prints against
  * the kernel's `linux/spi/spidev.h`.
  */
class SpiDevSuite extends FunSuite {

  private def wrap(bytes: Array[Byte]): ByteBuffer =
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

  test("the size and the ioctl numbers are the kernel's") {
    assertEquals(SpiDev.TransferSize, 32)
    assertEquals(SpiDev.WriteMode, 1073834753L)
    assertEquals(SpiDev.WriteBitsPerWord, 1073834755L)
    assertEquals(SpiDev.WriteMaxSpeedHz, 1074031364L)
    assertEquals(SpiDev.Message, 1075866368L)
  }

  test("the modes are the kernel's SPI_MODE_0 to SPI_MODE_3") {
    assertEquals(
      SpiMode.values.toList.map(SpiDev.modeBits),
      List[Byte](0, 1, 2, 3)
    )
  }

  test("a transfer has the addresses of its buffers and its length") {
    val transfer =
      wrap(SpiDev.transfer(0x1122334455667788L, 0x0102030405060708L, 300))
    assertEquals(transfer.getLong(0), 0x1122334455667788L)
    assertEquals(transfer.getLong(8), 0x0102030405060708L)
    assertEquals(transfer.getInt(16), 300)
    assertEquals(transfer.getInt(20), 0)
  }

  test("a speed is 4 little-endian bytes") {
    assertEquals(wrap(SpiDev.speedBytes(1000000)).getInt(0), 1000000)
  }
}
