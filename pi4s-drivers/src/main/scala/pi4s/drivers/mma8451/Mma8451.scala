package pi4s.drivers.mma8451

import cats.effect.{Resource, Temporal}
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.i2c.I2C
import scala.concurrent.duration.*

/** The MMA8451 accelerometer, on an I2C bus at 0x1C (address pin to ground) or
  * 0x1D (to Vcc). It samples continuously: each read is the last sample.
  */
final class Mma8451[F[_]] private (device: I2C[F], val fullScale: FullScale)(
    using F: Temporal[F]
) {

  /** The three axes' counts. */
  def raw: F[RawAcceleration] =
    device
      .writeRead(Registers.data, 6)
      .flatMap(bytes =>
        F.fromEither(
          Registers.acceleration
            .decodeValue(bytes.bits)
            .toEither
            .left
            .map(error => HardwareError.Unexpected(error.messageWithContext))
        )
      )

  /** The acceleration on the three axes, in g. */
  def acceleration: F[Acceleration] =
    raw.map { counts =>
      val perG = fullScale.countsPerG.toDouble
      Acceleration(counts.x / perG, counts.y / perG, counts.z / perG)
    }
}

object Mma8451 {

  /** The defaults are the sensor's finest: 2 g, 800 Hz and high resolution. */
  final case class Settings(
      fullScale: FullScale = FullScale.G2,
      dataRate: DataRate = DataRate.Hz800,
      oversampling: Oversampling = Oversampling.HighResolution
  )

  private val ResetPolls = 20
  private val ResetPoll  = 1.milli

  /** Checks that the device is an MMA8451, resets it, configures it, activates
    * it and waits for its first sample, then puts it in standby when the scope
    * ends.
    */
  def resource[F[_]](device: I2C[F], settings: Settings = Settings())(using
      F: Temporal[F]
  ): Resource[F, Mma8451[F]] =
    Resource
      .make(
        verify(device) >> device.write(Registers.reset) >> awaitReset(device)
      )(_ => device.write(Registers.standby))
      .evalTap(_ => configure(device, settings))
      .map(_ => new Mma8451[F](device, settings.fullScale))

  private def verify[F[_]](device: I2C[F])(using F: Temporal[F]): F[Unit] =
    device.writeRead(Registers.whoAmI, 1).flatMap { bytes =>
      val found = bytes.headOption.map(_ & 0xff)
      if (found.contains(Registers.ExpectedWhoAmI)) F.unit
      else
        F.raiseError(
          HardwareError.Unexpected(
            s"WHO_AM_I is ${found.fold("missing")(id => f"0x$id%02x")}, not an MMA8451's " +
              f"0x${Registers.ExpectedWhoAmI}%02x"
          )
        )
    }

  /** The sensor may not acknowledge while it resets, so a failed read is
    * another poll.
    */
  private def awaitReset[F[_]](
      device: I2C[F]
  )(using F: Temporal[F]): F[Unit] = {
    def poll(remaining: Int): F[Unit] =
      device.writeRead(Registers.ctrlReg2, 1).attempt.flatMap {
        case Right(bytes)
            if bytes.headOption
              .exists(byte => (byte & Registers.ResetBit) == 0) =>
          F.unit
        case _ if remaining > 1 => F.sleep(ResetPoll) >> poll(remaining - 1)
        case _                  =>
          F.raiseError(
            HardwareError.Unexpected("The MMA8451 did not finish its reset")
          )
      }
    poll(ResetPolls)
  }

  /** The sensor is in standby after a reset, where it can be configured; the
    * last write activates it.
    */
  private def configure[F[_]](device: I2C[F], settings: Settings)(using
      F: Temporal[F]
  ): F[Unit] =
    F.fromEither(
      (
        Registers.xyzDataCfgWrite(settings.fullScale),
        Registers.ctrlReg2Write(settings.oversampling),
        Registers.ctrlReg1Write(settings.dataRate, active = true)
      ).mapN(List(_, _, _)).left.map(HardwareError.Unexpected(_))
    ).flatMap(_.traverse_(device.write)) >> F.sleep(settings.dataRate.settle)
}
