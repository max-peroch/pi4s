import Dependencies._

ThisBuild / scalaVersion := "3.9.0"
ThisBuild / organization := "io.github.max-peroch"
ThisBuild / homepage     := Some(uri("https://github.com/max-peroch/pi4s"))
ThisBuild / licenses     := List(License.Apache2)
ThisBuild / developers   := List(
  Developer(
    "max-peroch",
    "max-peroch",
    "",
    uri("https://github.com/max-peroch")
  )
)
ThisBuild / scalafmtOnCompile := true
ThisBuild / scalacOptions     := Seq(
  "-Wunused:all",
  "-Werror"
)

// Linking a Scala Native binary needs a lot of memory; do one at a time.
Global / concurrentRestrictions += Tags.limit(NativeTags.Link, 1)

// Checked, in binary compatibility, against the version released before the one being built
// (`mimaReportBinaryIssues`). There is nothing to compare with until the first release.
lazy val againstLastRelease = Seq(
  mimaPreviousArtifacts := previousStableVersion.value
    .map(version => organization.value %% moduleName.value % version)
    .toSet
)

// The JVM talks to the kernel through FFM (java.lang.foreign), final in JDK 22:
// `-release 22` keeps the build off newer-only APIs. Native access is granted to
// the tests, and `deny` makes a missing grant a hard failure, so they already run
// under the strict mode a later JDK is expected to make the default.
lazy val jvm22 = Seq(
  scalacOptions ++= Seq("-release", "22"),
  Test / fork := true,
  Test / javaOptions ++= Seq(
    "--enable-native-access=ALL-UNNAMED",
    "--illegal-native-access=deny"
  )
)

// cats-effect-testkit's scalacheck is built against Scala Native's
// test-interface 0.5.8; the plugin brings a newer one, of the same 0.5 line.
lazy val nativeTests = Seq(
  libraryDependencySchemes += "org.scala-native" % "test-interface_native0.5_3" % VersionScheme.Always
)

lazy val testing = Seq(
  libraryDependencies ++= Seq(munit, munitCatsEffect, catsEffectTestkit)
)

lazy val root = rootProject
  .aggregate(
    pi4sCore.jvm,
    pi4sCore.js,
    pi4sCore.native,
    pi4sMock.jvm,
    pi4sMock.js,
    pi4sMock.native,
    pi4sDrivers.jvm,
    pi4sDrivers.js,
    pi4sDrivers.native,
    pi4s.jvm,
    pi4s.js,
    pi4s.native,
    pi4sOtel4s.jvm,
    pi4sOtel4s.js,
    pi4sOtel4s.native,
    pi4sSmoketest.jvm,
    pi4sSmoketest.js,
    pi4sSmoketest.native
  )
  .settings(
    name           := "pi4s-root",
    publish / skip := true
  )

// The algebras (`DigitalOutput[F]`, `DigitalInput[F]`, `I2C[F]`, `Spi[F]`,
// `Pwm[F]`) and the opaque types they share. Pure: no platform code.
lazy val pi4sCore = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Pure)
  .in(file("pi4s-core"))
  .jvmSettings(jvm22)
  .nativeSettings(nativeTests)
  .settings(
    againstLastRelease,
    testing,
    name := "pi4s-core",
    libraryDependencies ++= Seq(catsEffect, fs2Core, scodecBits)
  )

// A backend over `Ref` and `Queue`, on all three platforms: for the tests of the
// drivers and of everything above, and for UIs.
lazy val pi4sMock = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Pure)
  .in(file("pi4s-mock"))
  .dependsOn(pi4sCore)
  .jvmSettings(jvm22)
  .nativeSettings(nativeTests)
  .settings(
    againstLastRelease,
    testing,
    name := "pi4s-mock"
  )

// Sensor and chip drivers: pure `scodec` codecs over register maps, generic in `F`.
lazy val pi4sDrivers = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Pure)
  .in(file("pi4s-drivers"))
  .dependsOn(pi4sCore, pi4sMock % Test)
  .jvmSettings(jvm22)
  .nativeSettings(nativeTests)
  .settings(
    againstLastRelease,
    testing,
    name := "pi4s-drivers",
    libraryDependencies += scodecCore
  )

// The backends over the Linux kernel interfaces: FFM on the JVM, `extern` on
// Scala Native, and on Scala.js a remote backend to a daemon on the Pi (browsers
// have no GPIO and Node has no `ioctl`).
lazy val pi4s = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Full)
  .in(file("pi4s"))
  .dependsOn(pi4sCore, pi4sMock % Test)
  .jvmSettings(jvm22)
  .nativeSettings(nativeTests)
  // On Node.js, `koffi` is `require`d: the output is a CommonJS module, and finds
  // `node_modules` above `target`.
  .jsSettings(
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.CommonJSModule))
  )
  .settings(
    againstLastRelease,
    testing,
    name := "pi4s"
  )

// OpenTelemetry for any `Pi`: a span per call, and metrics. The tests read what is
// recorded through the OpenTelemetry Java SDK's testkit, so they run on the JVM only.
lazy val pi4sOtel4s = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Full)
  .in(file("pi4s-otel4s"))
  .dependsOn(pi4sCore, pi4sMock % Test)
  .settings(
    againstLastRelease,
    name := "pi4s-otel4s",
    libraryDependencies ++= Seq(otel4sCoreTrace, otel4sCoreMetrics)
  )
  .jvmSettings(
    jvm22,
    libraryDependencies ++= Seq(munit, munitCatsEffect, otel4sOteljavaTestkit)
  )
  .nativeSettings(nativeTests)

// The program to run on a Raspberry Pi, with a few jumpers and a sensor board, to see that
// each backend drives real hardware: a pass/fail summary per check. Not published.
// `run` needs native access on the JVM, and `koffi` above `target` on Node.js.
lazy val pi4sSmoketest = crossProject(JVMPlatform, JSPlatform, NativePlatform)
  .crossType(CrossType.Pure)
  .in(file("pi4s-smoketest"))
  .dependsOn(pi4s, pi4sDrivers, pi4sMock % Test)
  .jvmSettings(
    jvm22,
    run / fork := true,
    run / javaOptions += "--enable-native-access=ALL-UNNAMED"
  )
  .jsSettings(
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.CommonJSModule)),
    scalaJSUseMainModuleInitializer := true
  )
  .nativeSettings(nativeTests)
  .settings(
    testing,
    name           := "pi4s-smoketest",
    publish / skip := true
  )
