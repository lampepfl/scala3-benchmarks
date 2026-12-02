package bench

import org.openjdk.jmh.annotations.Benchmark

import bench.compilers.Interactive

class InteractiveBenchmarksWeekly extends InteractiveBenchmarks:

  /** The first request of a new driver, opening a file of tastyQuery, the rest
   *  of tastyQuery being the source path.
   */
  @Benchmark
  def interactiveFirstRequestSourcePathTastyQuery(state: TastyQuerySourcePathFirstRequest) =
    Interactive.run(state.driver, state.first._1, state.first._2)

  /** After a first request opening a file of tastyQuery, opening 4 other files
   *  in turn.
   */
  @Benchmark
  def interactiveLaterRequestsSourcePathTastyQuery(state: TastyQuerySourcePathLaterRequests) =
    for (uri, text) <- state.later do Interactive.run(state.driver, uri, text)
