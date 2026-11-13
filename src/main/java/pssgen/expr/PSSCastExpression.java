package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSStringInst;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

public class PSSCastExpression extends PSSExpression {

    PSSModel      m_lhs_casting_type;
    PSSExpression m_rhs_expression;
    /** "file:line:col: " of the cast, or "" for a cast parsed from no file */
    private transient String m_where;
    /** the cast as written, without white space */
    private transient String m_source;

    /**
     * Constructs a cast.
     *
     * @param lhs    the casting type
     * @param rhs    the operand
     * @param where  "file:line:col: " of the cast, which an error message starts with,
     *               or "" when the cast was parsed from no file
     * @param source the cast as written, without white space, which an error message quotes
     */
    public PSSCastExpression (PSSModel lhs, PSSExpression rhs, String where, String source) {
        m_lhs_casting_type = lhs;
        m_rhs_expression   = rhs;
        m_where            = where;
        m_source           = source;
    }

    /** A cast is random when its operand is. */
    @Override
    public boolean isRandomable (PSSInst var) {
        return m_rhs_expression.isRandomable(var);
    }

    /** The fields of the operand, so that the solver draws them for the constraint. */
    @Override
    public ArrayList<PSSInst> getInsts (PSSInst var) {
        return m_rhs_expression.getInsts(var);
    }

    @Override
    public PSSVal eval (PSSInst var) {
        if (m_rhs_expression instanceof PSSPrimaryExpression) {
            PSSVal val = m_rhs_expression.eval(var);
            if (val instanceof PSSStringVal)
                rejectString();
            return convert(val);
        }
        ArrayList<PSSInst> insts = m_rhs_expression.getInsts(var);
        if (insts.size() > 0) {
            PSSInst rhs_inst = insts.get(0);
            if (rhs_inst instanceof PSSStringInst && isReference())
                rejectString();
            if (!(rhs_inst instanceof PSSIntInst)) {
                PSSMessage.Fatal("Casting < " + rhs_inst.getClass().getSimpleName() + " > is not yet support.");
            }
            return convert(m_rhs_expression.eval(var));
        }
        PSSMessage.Fatal("Casting < " + m_rhs_expression.getClass().getSimpleName() + " > ( " + m_rhs_expression.getText() + " ) is not yet support.");
        return null;
    }

    /**
     * Returns true when the operand is a path or a call, whose one field is its value.
     * The first field of a compound operand is not its value: in {@code (int) (s == "a")}
     * it is the string {@code s}, while the value cast is Boolean.
     */
    private boolean isReference () {
        return m_rhs_expression instanceof PSSRefPathExpression
                || m_rhs_expression instanceof PSSMemberPathElemExpression
                || m_rhs_expression instanceof PSSFunctionCallExpression;
    }

    /**
     * PSS 3.1 Section 7.12.1 a): only a numeric, Boolean or enumeration value, cast to
     * such a type, and a reference value, cast to a compatible reference type, can be
     * cast; a string value is neither.
     */
    private void rejectString () {
        PSSMessage.Error("PSS 3.1 Section 7.12.1", m_where
                + "a string value cannot be cast: '" + m_source + "'");
    }

    /**
     * PSS 3.1 Section 7.12.1: the value of the operand represented as the casting type.
     * The conversion works on a copy, so the operand (a field, a literal) keeps its
     * own value and type.
     */
    private PSSVal convert (PSSVal val) {
        PSSVal res = val;
        if (val instanceof PSSIntVal) {
            res = new PSSIntVal(val.toBigInteger(), val.getTypeModel());
        } else if (val instanceof PSSBoolVal) {
            res = PSSBoolVal.literal(String.valueOf(val.toBool()));
        }
        res.setTypeModel(m_lhs_casting_type);
        return res;
    }

    @Override
    public String getText() {
        return "(" + m_lhs_casting_type.getText() + ")" + m_rhs_expression.getText();
    }
}
