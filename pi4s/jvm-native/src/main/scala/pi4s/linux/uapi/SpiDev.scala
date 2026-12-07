package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}
import pi4s.spi.SpiMode

/** The kernel's `spidev` interface (`linux/spi/spidev.h`), as bytes. A
  * transfer's struct holds the addresses of its buffers as plain `__u64`s, so
  * each platform gives the addresses of the memory it allocated and this object
  * has the rest.
  *
  * The numbers are pinned in `SpiDevSuite` to the values
  * `scripts/gpio-layout/spi-check.c` prints against the kernel's header.
  */
private[pi4s] object SpiDev {

  // struct spi_ioc_transfer { __u64 tx_buf; __u64 rx_buf; __u32 len; __u32 speed_hz; ... }
  val TransferSize: Int = 32

  private val Magic = 'k'.toInt

  // _IOW(type, nr, size): the direction (write, 1) in bits 30-31, the size in 16-29
  private def iow(number: Int, size: Int): Long =
    (1L << 30) | (size.toLong << 16) | (Magic.toLong << 8) | number.toLong

  val WriteMode: Long        = iow(1, 1)
  val WriteBitsPerWord: Long = iow(3, 1)
  val WriteMaxSpeedHz: Long  = iow(4, 4)

  /** `SPI_IOC_MESSAGE(1)`: a transfer of one message. */
  val Message: Long = iow(0, TransferSize)

  /** Words of 8 bits: what the devices on a Pi's header speak. */
  val BitsPerWord: Byte = 8

  def modeBits(mode: SpiMode): Byte = mode match {
    case SpiMode.Mode0 => 0
    case SpiMode.Mode1 => 1
    case SpiMode.Mode2 => 2
    case SpiMode.Mode3 => 3
  }

  /** The 4 bytes of a speed, for `WriteMaxSpeedHz`. */
  def speedBytes(hertz: Int): Array[Byte] = {
    val bytes = new Array[Byte](4)
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(0, hertz)
    bytes
  }

  /** One full-duplex message of `length` bytes, out of the memory at
    * `txAddress` and into the memory at `rxAddress`, at the speed the device
    * was configured with.
    */
  def transfer(txAddress: Long, rxAddress: Long, length: Int): Array[Byte] = {
    val bytes    = new Array[Byte](TransferSize)
    val transfer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    transfer.putLong(0, txAddress)
    transfer.putLong(8, rxAddress)
    transfer.putInt(16, length)
    bytes
  }
}
