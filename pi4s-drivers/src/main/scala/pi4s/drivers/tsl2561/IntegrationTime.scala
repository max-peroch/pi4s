package pi4s.drivers.tsl2561

import scala.concurrent.duration.*

/** How long the sensor integrates the light for each reading: a longer time is
  * more sensitive and slower. `settle` is how long to wait for the first
  * reading after a start, the integration time and a margin (the datasheet's
  * times are 13.7, 101 and 402 ms).
  */
enum IntegrationTime(val settle: FiniteDuration) {
  case Ms14  extends IntegrationTime(15.millis)
  case Ms101 extends IntegrationTime(110.millis)
  case Ms402 extends IntegrationTime(420.millis)
}
