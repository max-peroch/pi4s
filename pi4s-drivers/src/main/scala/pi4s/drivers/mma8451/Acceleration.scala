package pi4s.drivers.mma8451

/** The acceleration on three axes, in g: 1.0 is Earth's gravity. */
final case class Acceleration(x: Double, y: Double, z: Double) {

  def inMetersPerSecondSquared: Acceleration =
    Acceleration(
      x * Acceleration.StandardGravity,
      y * Acceleration.StandardGravity,
      z * Acceleration.StandardGravity
    )
}

object Acceleration {

  /** One g, in metres per second squared. */
  val StandardGravity: Double = 9.80665
}
