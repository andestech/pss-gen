package pssgen.proc;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.model.PSSIntModel;
import pssgen.value.PSSIntVal;

/**
 * This class models procedural repeat statements.
 */
public class PSSRepeatProcStmt extends PSSProcStmt {

    /**
     * The index variable of a repeat statement, which is read-only: its value shall not
     * be changed within the loop body (PSS 3.1 Section 20.7.6.1 c)). An assignment
     * recognizes it by its class, to name the rule in its message. It is an int, as the
     * index of an activity repeat is, and its values, 0 up to one less than the count,
     * are stored at that type, so int is the type of its value.
     */
    static final class Index extends PSSIntInst {
        Index(String id) {
            super(id, false, PSSIntModel.DEFAULT_INT_SIZE, true);
        }

        @Override
        public boolean hasDeclaredType() {
            return true;
        }
    }

    /** an optional index identifier */
    String m_index_identifier = null;

    /** the count expression */
    PSSExpression m_count = null;;

    /** the procedural expression */
    PSSProcStmt m_stmt = null;

    private final transient String m_where;

    /**
     * Construct a procedural repeat statement.
     *
     * @param index an index string
     * @param count an expression
     * @param stmt  a procedural statement
     */
    public PSSRepeatProcStmt(String index, PSSExpression count, PSSProcStmt stmt) {
        this(index, count, stmt, "");
    }

    /**
     * @param where the location of the count expression, as the head of an error message
     *              prints it, or "" for a repeat written in no file
     */
    public PSSRepeatProcStmt(String index, PSSExpression count, PSSProcStmt stmt, String where) {
        super();
        m_where = where;
        m_index_identifier = index;
        m_count = count;
        m_stmt = stmt;
        m_stmt.setParent(this);
    }

    @Override
    public void eval(PSSInst inst) {
        PSSNamespaceInst repeat_inst = new PSSNamespaceInst("");
        inst.addInst(repeat_inst);

        PSSInst index_inst = null;
        if (m_index_identifier != null) {
            index_inst = new Index(m_index_identifier);
            repeat_inst.addInst(index_inst);
        }

        int count = PSSTyped.repeatCount("PSS 3.1 Section 20.7.6.1", m_where, m_count, inst).toInt();
        try {
            for (int i = 0; i < count; i++) {
                if (index_inst != null) {
                    index_inst.assign(new PSSIntVal(i));
                }
                try {
                    m_stmt.evalLocated(repeat_inst);
                } catch (PSSContinueException dontcare) {
                    // continue
                }
            }
        } catch (PSSBreakException dontcare) {
            // break
        }

        inst.removeInst(repeat_inst);
    }

    @Override
    public void dump(String indent) {
        String str_count = m_count.getText();

        System.out.println(indent + "repeat (" + str_count + ") {");
        m_stmt.dump(indent + "\t");
        System.out.println(indent + "}");
    }

}
