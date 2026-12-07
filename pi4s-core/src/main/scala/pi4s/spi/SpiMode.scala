package pi4s.spi

/** Clock polarity and phase: mode 0 is (0, 0), mode 1 is (0, 1), mode 2 is (1,
  * 0), mode 3 is (1, 1).
  */
enum SpiMode {
  case Mode0, Mode1, Mode2, Mode3
}
