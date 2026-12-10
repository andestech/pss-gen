package pssgen.util;

/**
 * Raised when PSSGen cannot continue, or stops on request (-help). Only PSSGenMain
 * reports it: main ends the process with getStatus() as the exit status, run returns
 * that status, so the rest of the code can be driven in-process without the JVM
 * exiting.
 */
public class PSSException extends RuntimeException {

    /** error ID such as "MAIN-0001" or ""; null for Fatal, usage and wrapped exceptions */
    private final String m_id;

    /** exact text for stdout, line terminator included; null when only the cause is reported or for a PSS-ERROR */
    private final String m_report;

    /** for a PSS-ERROR: when it was raised (System.currentTimeMillis()); -1 otherwise */
    private final long m_time;

    /** for a PSS-ERROR: the start time of the run, which its elapsed-time prefix counts from */
    private long m_start;

    /** exit status of the command line: 1 for a failure, 0 for a requested stop */
    private final int m_status;

    /** for a PSS-ERROR: true when its text already names the static constant being evaluated */
    private final boolean m_names_const;

    /** for a PSS-ERROR: true when it rejects the values that the solver has drawn only (see failedDraw) */
    private final boolean m_failed_draw;

    /** what the failure is about, e.g. the variable whose domain became empty; null when not known */
    private Object m_subject;

    private PSSException(String id, String msg, String report, long time, int status) {
        this(id, msg, report, time, status, false, false);
    }

    private PSSException(String id, String msg, String report, long time, int status, boolean names_const,
            boolean failed_draw) {
        super(msg);
        m_id = id;
        m_report = report;
        m_time = time;
        m_status = status;
        m_names_const = names_const;
        m_failed_draw = failed_draw;
    }

    private PSSException(Throwable cause) {
        super(cause);
        m_id = null;
        m_report = null;
        m_time = -1;
        m_status = 1;
        m_names_const = false;
        m_failed_draw = false;
    }

    /** The exception to throw for a failure that is reported by printing report. */
    public static RuntimeException create(String id, String msg, String report) {
        return new PSSException(id, msg, report, -1, 1);
    }

    /**
     * The exception for a PSS-ERROR raised at time; its report is
     * "[elapsed] PSS-ERROR: [id] msg" once the run has set its start time.
     */
    public static RuntimeException error(String id, String msg, long time) {
        return new PSSException(id, msg, null, time, 1);
    }

    /**
     * The exception for a PSS-ERROR raised at time while a static constant is evaluated,
     * whose text already names the constant.
     */
    public static RuntimeException errorInConst(String id, String msg, long time) {
        return new PSSException(id, msg, null, time, 1, true, false);
    }

    /**
     * The exception for a PSS-ERROR raised at time that follows from the values the
     * solver has drawn for its random fields only: the solver takes it as a constraint
     * that does not hold for this draw and draws again. Raised anywhere else, it is
     * reported as error() reports it.
     */
    public static RuntimeException failedDraw(String id, String msg, long time) {
        return new PSSException(id, msg, null, time, 1, false, true);
    }

    /** True when e is the exception of failedDraw(). */
    public static boolean isFailedDraw(RuntimeException e) {
        return e instanceof PSSException && ((PSSException) e).m_failed_draw;
    }

    /**
     * Returns this PSS-ERROR as failedDraw() makes it, the ID, the text and the time
     * staying the same: it follows from the values the solver has drawn only. A failure
     * that is no PSS-ERROR is returned as it is.
     *
     * @return the failure
     */
    public PSSException asFailedDraw() {
        if (m_time < 0 || m_failed_draw)
            return this;
        PSSException e = new PSSException(m_id, getMessage(), null, m_time, m_status, m_names_const, true);
        e.m_subject = m_subject;
        e.setStackTrace(getStackTrace());
        return e;
    }

    /**
     * Returns this PSS-ERROR with the static constant whose evaluation raised it named
     * after its text; the ID stays the same. Any other exception, or a PSS-ERROR that
     * names a constant already, is returned as it is.
     *
     * @param decl the constant's declaration as written, e.g. "K = mk(3)"
     */
    public PSSException inConst(String decl) {
        if (m_time < 0 || m_names_const)
            return this;
        PSSException e = new PSSException(m_id, getMessage() + " (while evaluating static const '" + decl + "')", null,
            m_time, m_status, true, m_failed_draw);
        e.m_subject = m_subject;
        e.setStackTrace(getStackTrace());
        return e;
    }

    /**
     * Returns this failure with detail appended to its text, the ID and the time
     * staying the same: for a PSS-ERROR to its message, for a Fatal to its report too.
     *
     * @param detail the text to append
     * @return the failure
     */
    public PSSException withDetail(String detail) {
        String report = m_report;
        if (report != null) {
            String eol = System.lineSeparator();
            report = (report.endsWith(eol) ? report.substring(0, report.length() - eol.length()) : report)
                + detail + eol;
        }
        PSSException e = new PSSException(m_id, getMessage() + detail, report, m_time, m_status, m_names_const,
            m_failed_draw);
        e.m_subject = m_subject;
        e.setStackTrace(getStackTrace());
        return e;
    }

    /**
     * Returns this PSS-ERROR with where before its text, when its text does not start
     * with a location of its own: the location of the statement or declaration whose
     * evaluation raised it, for a check that does not know where it is written. The ID,
     * the time and the rest stay the same. Any other failure, or an empty where, gives
     * this failure as it is.
     *
     * @param where the location as "file:line:col: ", or empty
     * @return the failure
     */
    public PSSException at(String where) {
        if (m_time < 0 || where == null || where.isEmpty() || LOCATED.matcher(getMessage()).lookingAt())
            return this;
        PSSException e = new PSSException(m_id, where + getMessage(), null, m_time, m_status, m_names_const,
            m_failed_draw);
        e.m_subject = m_subject;
        e.setStackTrace(getStackTrace());
        return e;
    }

    /** the "file:line:col: " that starts a located message */
    private static final java.util.regex.Pattern LOCATED = java.util.regex.Pattern.compile("[^:\\n]+:\\d+:\\d+: ");

    /**
     * Records what this failure is about, which its text names by a path that may not
     * tell it apart, e.g. the variable whose domain became empty.
     *
     * @param subject the object; null leaves the record as it is
     * @return this failure
     */
    public PSSException withSubject(Object subject) {
        if (subject != null)
            m_subject = subject;
        return this;
    }

    /** @return what this failure is about (see withSubject), or null when not known */
    public Object getSubject() {
        return m_subject;
    }

    /** The exception that ends a run that was asked to stop (-help) after printing report. */
    public static RuntimeException stop(String report) {
        return new PSSException(null, "stop", report, -1, 0);
    }

    /** e itself when it is a PSSException; otherwise e wrapped, reported by its stack trace. */
    public static RuntimeException wrap(Exception e) {
        return e instanceof PSSException ? (PSSException) e : new PSSException(e);
    }

    public String getID() {
        return m_id;
    }

    /** The start time of the run that raised this exception; a PSS-ERROR report needs it. */
    public void setStartTime(long start) {
        m_start = start;
    }

    public String getReport() {
        if (m_time >= 0) {
            double elapsedSeconds = (m_time - m_start) / 1000.0;
            return String.format("[%.3fs] PSS-ERROR: [%s] %s\n", elapsedSeconds, m_id, getMessage());
        }
        return m_report;
    }

    public int getStatus() {
        return m_status;
    }

}
