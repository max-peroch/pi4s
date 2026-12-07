package pi4s.drivers.mma8451

/** The three axes' counts: 14 bits, signed. */
final case class RawAcceleration(x: Int, y: Int, z: Int)
