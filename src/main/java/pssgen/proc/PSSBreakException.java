package pssgen.proc;

public class PSSBreakException extends RuntimeException {

    /** the location of the 'break' statement as "file:line:col: ", or empty */
    private final String m_where;

    public PSSBreakException(String where) {
        m_where = where == null ? "" : where;
    }

    public String getWhere() {
        return m_where;
    }
}
