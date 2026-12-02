package bench

import java.net.URI
import java.nio.file.{Files, Paths}
import java.util.concurrent.TimeUnit.MILLISECONDS

import scala.collection.mutable
import scala.compiletime.uninitialized

import dotty.tools.dotc.interactive.InteractiveDriver

import org.openjdk.jmh.annotations.{
  BenchmarkMode,
  Fork,
  Level,
  Measurement,
  OutputTimeUnit,
  Scope,
  Setup,
  State,
  TearDown,
  Warmup,
}
import org.openjdk.jmh.infra.{BenchmarkParams, IterationParams}
import org.openjdk.jmh.runner.IterationType

import bench.compilers.Interactive

/** Benchmarks of `InteractiveDriver`, the compiler used by IDEs, on code that
 *  is only available as sources: the classes it refers to are loaded from the
 *  source path. Each request typechecks the open file again, in a new run.
 *
 *  The creation of the drivers, and the requests before the measured ones, are
 *  not measured.
 */
@Fork(
  value = 1,
  jvmArgsPrepend = Array("-XX:+PrintCommandLineFlags", "-Xms8G", "-Xmx8G", "--sun-misc-unsafe-memory-access=allow"),
)
@Warmup(iterations = 30)
@Measurement(iterations = 10)
@BenchmarkMode(Array(org.openjdk.jmh.annotations.Mode.SingleShotTime))
@State(Scope.Benchmark)
@OutputTimeUnit(MILLISECONDS)
abstract class InteractiveBenchmarks

/** tastyQuery as the source path, with its files open in turn, and a new driver
 *  for each iteration. No classfiles generated before (or as part of) requests.
 */
abstract class TastyQuerySourcePath:
  private val sourceDirs: Seq[String] =
    Config.tastyQuery.sources.map(s => s.take(s.indexOf("/src/main/scala/") + "/src/main/scala".length)).distinct
  private val settings: List[String] =
    (Config.tastyQuery.options.filterNot(_ == "-Werror") ++
      Seq("-sourcepath", sourceDirs.mkString(java.io.File.pathSeparator))).toList

  private def file(name: String): (URI, String) =
    val path = Paths.get(Config.tastyQuery.sources.find(_.endsWith(s"/tastyquery/$name")).get)
    (path.toUri, Files.readString(path))

  val first: (URI, String) = file("Subtyping.scala")
  val later: List[(URI, String)] =
    List("TypeOps.scala", "Erasure.scala", "TypeMatching.scala", "Annotations.scala").map(file)

  /** Requests before the measured ones, which are not measured. */
  protected def prepare(driver: InteractiveDriver): Unit = ()

  private val measured = mutable.Queue.empty[InteractiveDriver]
  var driver: InteractiveDriver = uninitialized

  private def preparedDriver(): InteractiveDriver =
    val driver = Interactive.newDriver(settings)
    prepare(driver)
    driver

  @Setup(Level.Trial)
  def setupTrial(params: BenchmarkParams): Unit =
    println(s"\nLazy source path: ${Interactive.lazySourcePath}")
    for _ <- 1 to params.getMeasurement.getCount do measured.enqueue(preparedDriver())

  @Setup(Level.Iteration)
  def setupIteration(params: IterationParams): Unit =
    driver =
      if params.getType == IterationType.MEASUREMENT && measured.nonEmpty then measured.dequeue()
      else preparedDriver()

  @TearDown(Level.Iteration)
  def tearDownIteration(): Unit = driver = null

  @TearDown(Level.Trial)
  def tearDownTrial(): Unit = measured.clear()

@State(Scope.Benchmark)
class TastyQuerySourcePathFirstRequest extends TastyQuerySourcePath

@State(Scope.Benchmark)
class TastyQuerySourcePathLaterRequests extends TastyQuerySourcePath:
  // not quite how metals does things (there a separate pc is assigned to each file), 
  // but simulates the overhead of multiple subsequent requests well
  override protected def prepare(driver: InteractiveDriver): Unit = Interactive.run(driver, first._1, first._2)
