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
     * True when eval casts the operand rather than stop at it: a literal that is not a
     * string, or an operand whose first field is an integer field, which includes an
     * enum field (PSSIntInst and its subclasses). The fields are found as eval finds them:
     * the path of the operand is resolved (getInsts), which runs its calls, subscripts and
     * built-in methods.
     */
    private boolean castable (PSSInst var) {
        if (m_rhs_expression instanceof PSSPrimaryExpression)
            return !(((PSSPrimaryExpression) m_rhs_expression).m_val instanceof PSSStringVal);
        ArrayList<PSSInst> insts = m_rhs_expression.getInsts(var);
        return insts.size() > 0 && insts.get(0) instanceof PSSIntInst;
    }

    /**
     * PSS 3.1 Table 21: the casting type, whatever the operand: an integer type for an
     * int or bit casting type, BOOL for bool, NONE for an enum and any other casting
     * type.
     */
    @Override
    public PSSExprType selfType (PSSInst scope) {
        return PSSExprType.forModel(m_lhs_casting_type);
    }

    /**
     * PSS 3.1 Section 7.12.1 d) for a cast to an integer type t. An operand of an integer
     * type is the source of an assignment-like context whose target has type t (Section
     * 8.7.2), then truncated to t; its fields are found once, as eval finds them, before
     * it is evaluated, so it is evaluated as often as eval evaluates it. An operand of any
     * other type (an enum, a Boolean, a value held as given) is not typed: the value eval
     * of the cast gives, Section 7.12.1 a) and b), when it is an integer or a Boolean
     * value, is taken as a value of type t, truncated to it, without a second evaluation;
     * any other value is returned as eval gives it, and an error of eval (an operand that
     * is not castable, a string) stays that error. The result is converted to p as an
     * operand of type t; with a p that is not an integer type it is the value at t. A
     * cast to a type that is not an integer type, bool among them, evaluates as eval
     * does; so does an operand of an integer type that eval does not cast: the path of
     * the operand is then resolved a second time, by eval, with whatever that runs,
     * before eval reports its error.
     */
    @Override
    public PSSVal evalAt (PSSInst scope, PSSExprType p) {
        PSSExprType t = selfType(scope);
        if (!t.isInt())
            return eval(scope);
        PSSExprType operand = m_rhs_expression.selfType(scope);
        PSSVal v;
        if (operand.isInt()) {
            if (!castable(scope))
                return eval(scope);
            v = m_rhs_expression.evalAt(scope, operand.assignTo(t));
        } else {
            v = eval(scope);
            if (!(v instanceof PSSIntVal || v instanceof PSSBoolVal))
                return v;
        }
        return PSSTyped.convert(PSSTypedArith.at(v.toBigInteger(), t), t, p);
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
