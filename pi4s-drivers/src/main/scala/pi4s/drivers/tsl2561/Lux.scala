package pi4s.drivers.tsl2561

/** The datasheet's integer calculation of lux from the two channels, with the
  * coefficients of the T, FN and CL packages. Lux is the light's brightness as
  * the eye sees it.
  */
object Lux {

  private val LuxScale   = 14
  private val RatioScale = 9
  private val ChScale    = 10

  // The channels' scale for the integration times shorter than 402 ms, as 2^ChScale is for it
  private val ChScaleTint0 = 0x7517L
  private val ChScaleTint1 = 0x0fe7L

  /** A line of the datasheet's table: for an infrared to broadband ratio up to
    * `maxRatio` (scaled by 2^RatioScale), lux is `b * broadband - m * infrared`
    * (scaled by 2^LuxScale).
    */
  private final case class Segment(maxRatio: Long, b: Long, m: Long)

  private val segments = List(
    Segment(0x0040, 0x01f2, 0x01be),
    Segment(0x0080, 0x0214, 0x02d1),
    Segment(0x00c0, 0x023f, 0x037b),
    Segment(0x0100, 0x0270, 0x03fe),
    Segment(0x0138, 0x016f, 0x01fc),
    Segment(0x019a, 0x00d2, 0x00fb),
    Segment(0x029a, 0x0018, 0x0012)
  )

  /** A channel at or above this count is saturated: the light is brighter than
    * the integration time can measure.
    */
  private def clipping(integration: IntegrationTime): Int = integration match {
    case IntegrationTime.Ms14  => 4900
    case IntegrationTime.Ms101 => 37000
    case IntegrationTime.Ms402 => 65000
  }

  private def scale(integration: IntegrationTime, gain: Gain): Long = {
    val forTime = integration match {
      case IntegrationTime.Ms14  => ChScaleTint0
      case IntegrationTime.Ms101 => ChScaleTint1
      case IntegrationTime.Ms402 => 1L << ChScale
    }
    // The datasheet's figures are for 16x: at 1x the counts are 16 times lower
    gain match {
      case Gain.X16 => forTime
      case Gain.X1  => forTime << 4
    }
  }

  /** The lux of `reading`, or `None` when a channel is saturated, so the
    * reading says nothing about how bright the light is: use a shorter
    * integration time or a lower gain.
    */
  def calculate(
      reading: Reading,
      gain: Gain,
      integration: IntegrationTime
  ): Option[Int] =
    if (
      reading.broadband > clipping(integration) || reading.infrared > clipping(
        integration
      )
    ) None
    else {
      val chScale   = scale(integration, gain)
      val broadband = (reading.broadband.toLong * chScale) >> ChScale
      val infrared  = (reading.infrared.toLong * chScale) >> ChScale
      val ratio1    =
        if (broadband != 0L) (infrared << (RatioScale + 1)) / broadband else 0L
      val ratio  = (ratio1 + 1) >> 1
      val (b, m) = segments
        .find(ratio <= _.maxRatio)
        .fold((0L, 0L))(segment => (segment.b, segment.m))
      val temp =
        Math.max(0L, broadband * b - infrared * m) + (1L << (LuxScale - 1))
      Some((temp >> LuxScale).toInt)
    }
}
