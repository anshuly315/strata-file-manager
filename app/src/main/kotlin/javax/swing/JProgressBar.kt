package javax.swing

/**
 * Android has no Swing. The RAR library (unrar5j) names this desktop progress bar in one field and one parameter, always
 * left null, and never calls it; this empty stand-in lets Android check that code without a missing class.
 */
open class JProgressBar
