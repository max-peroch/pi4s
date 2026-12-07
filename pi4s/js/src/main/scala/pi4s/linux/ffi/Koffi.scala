package pi4s.linux.ffi

import scala.scalajs.js
import scala.scalajs.js.annotation.{JSImport, JSName}
import scala.scalajs.js.typedarray.Uint8Array

/** The part of [koffi](https://koffi.dev) the backend uses: a C FFI for Node.js
  * whose prebuilt binaries need no compiler. Node has no `ioctl`, and this is
  * how Scala.js reaches the kernel, as FFM does on the JVM and `extern` on
  * Scala Native.
  *
  * It is `require`d, so it is on Node.js only: a browser has no GPIO.
  */
@js.native
@JSImport("koffi", JSImport.Namespace)
private[ffi] object Koffi extends js.Object {

  def load(path: String): Library = js.native

  /** The `errno` of the last call, read on the thread of the caller. */
  def errno(): Int = js.native

  /** `length` values of `valueType`, in memory that does not move: what the
    * kernel's structs can point to. A pointer without a reference left is
    * freed.
    */
  def alloc(valueType: String, length: Int): js.Object = js.native

  def address(pointer: js.Object): js.BigInt = js.native

  def encode(
      pointer: js.Object,
      valueType: String,
      value: js.Array[Int],
      length: Int
  ): Unit = js.native

  def decode(pointer: js.Object, valueType: String, length: Int): Uint8Array =
    js.native

  /** The platform's constants, such as `os.errno.EAGAIN`. */
  val os: js.Dynamic = js.native
}

@js.native
private[ffi] trait Library extends js.Object {

  /** A function of the library, from its C declaration. A variadic one ends in
    * `...`, and is called with a type and a value for each extra argument.
    */
  def func(declaration: String): NativeFunction = js.native
}

@js.native
private[ffi] trait NativeFunction extends js.Object {

  /** A call that runs now, on this thread. */
  def apply(arguments: js.Any*): js.Any = js.native

  /** A call that runs on a worker thread, and ends with
    * `callback(error, result)`. A variadic function cannot be called this way.
    */
  @JSName("async")
  def callAsync(arguments: js.Any*): Unit = js.native
}
