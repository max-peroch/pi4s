package pi4s.drivers.mma8451

/** The trade between noise and power: `HighResolution` is the least noisy and
  * takes the most power, `LowPower` the opposite.
  */
enum Oversampling {
  case Normal, LowNoiseLowPower, HighResolution, LowPower
}
