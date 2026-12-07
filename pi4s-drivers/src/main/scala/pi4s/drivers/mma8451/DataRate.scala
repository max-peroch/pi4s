package pi4s.drivers.mma8451

import scala.concurrent.duration.*

/** How many samples the sensor takes each second. `settle` is how long to wait
  * for the first sample after the sensor is activated: a sample period, rounded
  * up, and a millisecond.
  */
enum DataRate(val hertz: Double) {
  case Hz800  extends DataRate(800.0)
  case Hz400  extends DataRate(400.0)
  case Hz200  extends DataRate(200.0)
  case Hz100  extends DataRate(100.0)
  case Hz50   extends DataRate(50.0)
  case Hz12_5 extends DataRate(12.5)
  case Hz6_25 extends DataRate(6.25)
  case Hz1_56 extends DataRate(1.56)

  def settle: FiniteDuration = (Math.ceil(1000.0 / hertz).toLong + 1L).millis
}
