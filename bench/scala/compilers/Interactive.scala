package bench.compilers

import java.net.URI
import java.nio.file.Paths

import dotty.tools.dotc.interactive.InteractiveDriver
import dotty.tools.dotc.interfaces.Diagnostic
import dotty.tools.dotc.interfaces.Diagnostic.ERROR

/** Creates and uses `InteractiveDriver`s, the compiler instances used by IDEs,
 *  across Scala versions.
 *
 *  The constructor changed over time, so the driver is created by reflection:
 *    - before 3.10.0-RC1: `InteractiveDriver(settings)`,
 *    - from 3.10.0-RC1: `InteractiveDriver(settings, logicalRootPackage)`,
 *    - with lazy source paths merged (https://github.com/scala/scala3/pull/27695):
 *      `InteractiveDriver(settings, logicalRootPackage, lazySourcePath, transformLateTree)`.
 *
 *  When the compiler supports it, the files loaded from the source path are
 *  completed lazily, as in the presentation compiler.
 */
object Interactive:

  private val driverClass = classOf[InteractiveDriver]

  /** Whether the drivers created complete the files loaded from the source path
   *  lazily.
   */
  val lazySourcePath: Boolean = driverClass.getConstructors.exists(_.getParameterCount == 4)

  private def noLogicalRootPackage: AnyRef =
    val module = Class.forName("dotty.tools.dotc.interactive.CachedLogicalPackage$")
    val instance = module.getField("MODULE$").get(null)
    module.getMethod("none").invoke(instance)

  def newDriver(settings: List[String]): InteractiveDriver =
    val constructors = driverClass.getConstructors.map(c => c.getParameterCount -> c).toMap
    val driver =
      if lazySourcePath then
        // `transformLateTree` is an `untpd.Tree => Context ?=> untpd.Tree`; both functions erase to `Function1`.
        val identity: Any => Any => Any = tree => _ => tree
        constructors(4).newInstance(settings, noLogicalRootPackage, java.lang.Boolean.TRUE, identity)
      else if constructors.contains(2) then constructors(2).newInstance(settings, noLogicalRootPackage)
      else constructors(1).newInstance(settings)
    driver.asInstanceOf[InteractiveDriver]

  /** Typechecks `text` as the content of the open file `uri`, as on every IDE
   *  request.
   */
  def run(driver: InteractiveDriver, uri: URI, text: String): Unit =
    val fileName = Paths.get(uri).getFileName.toString
    def inOpenFile(d: Diagnostic) =
      !d.position.isPresent || d.position.get.source.path.endsWith(fileName)
    val errors = driver.run(uri, text).filter(d => d.level == ERROR && inOpenFile(d))
    if errors.nonEmpty then
      throw new CompilationFailedException(s"Errors in $uri:\n${errors.map(_.message).mkString("\n")}")
