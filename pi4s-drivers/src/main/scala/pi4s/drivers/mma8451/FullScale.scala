package pi4s.drivers.mma8451

/** The range of acceleration the sensor measures, in g: a wider range is
  * coarser. `countsPerG` is the 14-bit counts in one g.
  */
enum FullScale(val countsPerG: Int) {
  case G2 extends FullScale(4096)
  case G4 extends FullScale(2048)
  case G8 extends FullScale(1024)
}
