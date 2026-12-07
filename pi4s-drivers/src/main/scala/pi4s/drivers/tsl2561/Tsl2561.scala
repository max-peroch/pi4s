package pi4s.drivers.tsl2561

import cats.effect.{Resource, Temporal}
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.i2c.I2C
import scodec.bits.{BitVector, ByteVector}

/** The TSL2561 light sensor, on an I2C bus at 0x29 (address pin to ground),
  * 0x39 (floating) or 0x49 (to Vcc). It integrates continuously: each read is
  * the last integration to finish.
  */
final class Tsl2561[F[_]] private (
    device: I2C[F],
    val gain: Gain,
    val integration: IntegrationTime
)(using F: Temporal[F]) {

  /** The two channels' counts. */
  def read: F[Reading] =
    (channel(Registers.broadbandCommand), channel(Registers.infraredCommand))
      .mapN(Reading.apply)

  /** The light in lux, or `None` when the sensor is saturated (see
    * [[Lux.calculate]]).
    */
  def lux: F[Option[Int]] =
    read.map(Lux.calculate(_, gain, integration))

  private def channel(command: ByteVector): F[Int] =
    device
      .writeRead(command, 2)
      .flatMap(bytes =>
        F.fromEither(
          Registers.channel
            .decodeValue(BitVector(bytes))
            .toEither
            .left
            .map(error => HardwareError.Unexpected(error.messageWithContext))
        )
      )
}

object Tsl2561 {

  /** Powers the sensor on with `gain` and `integration`, waits for its first
    * integration to finish, and powers it off when the scope ends.
    */
  def resource[F[_]](device: I2C[F], gain: Gain, integration: IntegrationTime)(
      using F: Temporal[F]
  ): Resource[F, Tsl2561[F]] =
    Resource
      .make(device.write(Registers.powerOn))(_ =>
        device.write(Registers.powerOff)
      )
      .evalTap(_ => configure(device, gain, integration))
      .map(_ => new Tsl2561[F](device, gain, integration))

  private def configure[F[_]](
      device: I2C[F],
      gain: Gain,
      integration: IntegrationTime
  )(using
      F: Temporal[F]
  ): F[Unit] =
    F.fromEither(
      Registers
        .timingWrite(gain, integration)
        .left
        .map(HardwareError.Unexpected(_))
    ).flatMap(device.write) >> F.sleep(integration.settle)
}
