package pssgen.proc;

public class PSSContinueException extends RuntimeException {

    /** the location of the 'continue' statement as "file:line:col: ", or empty */
    private final String m_where;

    public PSSContinueException(String where) {
        m_where = where == null ? "" : where;
    }

    public String getWhere() {
        return m_where;
    }
}
