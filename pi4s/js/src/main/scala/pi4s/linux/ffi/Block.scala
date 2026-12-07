package pi4s.linux.ffi

import java.nio.{ByteBuffer, ByteOrder}
import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** `length` bytes of memory that does not move, for a kernel struct to point
  * to. It is freed when no reference to it is left, so [[Block.keepAlive]] is
  * called after the call that uses its address.
  */
private[ffi] final class Block(length: Int) {

  private val pointer: js.Object = Koffi.alloc("uint8_t", Math.max(length, 1))

  def address: Long =
    java.lang.Long.parseUnsignedLong(Koffi.address(pointer).toString())

  def write(bytes: Array[Byte]): Unit =
    if (bytes.nonEmpty)
      Koffi.encode(
        pointer,
        "uint8_t",
        js.Array(bytes.map(byte => byte & 0xff).toSeq*),
        bytes.length
      )

  def read(count: Int): Array[Byte] =
    if (count == 0) Array.emptyByteArray
    else Block.toBytes(Koffi.decode(pointer, "uint8_t", count))

  private[ffi] def reference: js.Object = pointer
}

private[ffi] object Block {

  /** A call on the blocks that the optimiser cannot drop, so that each is
    * reachable until here: the kernel reads their addresses, which the garbage
    * collector does not know.
    */
  def keepAlive(blocks: Block*): Unit =
    js.Dynamic.global.Array.isArray(js.Array(blocks.map(_.reference)*)): Unit

  def toBytes(array: Uint8Array): Array[Byte] =
    int8Array2ByteArray(
      new Int8Array(array.buffer, array.byteOffset, array.length)
    )

  def toUint8Array(bytes: Array[Byte]): Uint8Array = {
    val signed = byteArray2Int8Array(bytes)
    new Uint8Array(signed.buffer, signed.byteOffset, signed.length)
  }

  /** `address` as the 8 little-endian bytes of a pointer, at `offset`. */
  def putAddress(bytes: Array[Byte], offset: Int, address: Long): Unit = {
    ByteBuffer
      .wrap(bytes)
      .order(ByteOrder.LITTLE_ENDIAN)
      .putLong(offset, address)
    ()
  }
}
