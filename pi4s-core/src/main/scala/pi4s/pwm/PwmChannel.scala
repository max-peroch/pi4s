package pi4s.pwm

/** Channel `channel` of `/sys/class/pwm/pwmchipN`, with `chip` the N. Neither
  * is negative: the only way to make one is [[PwmChannel.apply]], which checks
  * it.
  */
final class PwmChannel private (val chip: Int, val channel: Int) {

  override def equals(other: Any): Boolean = other match {
    case that: PwmChannel => chip == that.chip && channel == that.channel
    case _                => false
  }

  override def hashCode: Int = (chip, channel).##

  override def toString: String = s"PwmChannel($chip, $channel)"
}

object PwmChannel {

  def apply(chip: Int, channel: Int): Either[String, PwmChannel] =
    if (chip >= 0 && channel >= 0) Right(new PwmChannel(chip, channel))
    else Left(s"A PWM chip and channel are not negative: $chip, $channel")
}
