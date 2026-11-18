package pssgen.util;

/**
 * The messages that end a run. They keep no state: the report of a PSS-ERROR gets
 * its elapsed time from the run that catches it (PSSException.setStartTime). The
 * other messages belong to the run's PSSLog.
 */
public class PSSMessage {
	public static void Fatal(String msg) {
		String fullClassName = Thread.currentThread().getStackTrace()[2].getClassName();;
		String className = fullClassName.substring(fullClassName.lastIndexOf(".") + 1);
		String methodName = Thread.currentThread().getStackTrace()[2].getMethodName();
		int lineNumber = Thread.currentThread().getStackTrace()[2].getLineNumber();

		throw PSSException.create(null, msg,
			className + "." + methodName + "(), Ln" + lineNumber + ": " + msg + System.lineSeparator());
	}
	public static void Error(String ID, String msg){
		throw PSSException.error(ID, msg, System.currentTimeMillis());
	}
	/**
	 * The text of an [UNSUPPORTED] message for a construct that PSSGen parses but does
	 * not implement, after its location. Every such line holds the words "is not yet
	 * supported", which tools that read PSSGen's output match on.
	 *
	 * @param label the construct with its LRM section, e.g. "dist directive (PSS 3.1 Section 13.1.13)"
	 * @param text  the construct as written, usually without white space
	 * @return the text
	 */
	public static String unsupported(String label, String text) {
		return label + " is not yet supported: '" + text + "'";
	}
	/**
	 * As {@link #unsupported(String, String)}, with what the run met in the construct
	 * between the words "is not yet supported" and the construct as written.
	 *
	 * @param label  the construct with its LRM section
	 * @param detail what the run met, without a final colon
	 * @param text   the construct as written, usually without white space
	 * @return the text
	 */
	public static String unsupported(String label, String detail, String text) {
		return label + " is not yet supported: " + detail + ": '" + text + "'";
	}
	/** A PSS-ERROR raised while a static constant is evaluated, whose text names the constant. */
	public static void ErrorInConst(String ID, String msg){
		throw PSSException.errorInConst(ID, msg, System.currentTimeMillis());
	}
}
