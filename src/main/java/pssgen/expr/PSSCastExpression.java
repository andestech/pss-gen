package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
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

    /**
     * Constructs the cast that cast is, for a subclass that evaluates it in another way.
     *
     * @param cast the cast as the visitor built it
     */
    PSSCastExpression (PSSCastExpression cast) {
        this(cast.m_lhs_casting_type, cast.m_rhs_expression, cast.m_where, cast.m_source);
    }

    /**
     * True for the class of a cast: this class, or the one a comparison places for a cast
     * to a signed integer type (PSSSignedCastExpression), which reads the same operand.
     */
    static boolean isCast (Class<?> k) {
        return k == PSSCastExpression.class || k == PSSSignedCastExpression.class;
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

    /**
     * PSS 3.1 Section 7.12.1: the value of the operand represented as the casting type.
     * The operand is evaluated once; its value, an integer, an enum or a Boolean value
     * (7.12.1 a), b)), is converted, and any other value is rejected (see castValue).
     */
    @Override
    public PSSVal eval (PSSInst var) {
        return convert(castValue(m_rhs_expression.eval(var)));
    }

    /**
     * val, the value of the operand, when 7.12.1 a) lets it be cast to an integer type: an
     * integer value, which an enum value is, or a Boolean value. A string value and any
     * other value, of a struct, a collection or a chandle, stop the run with a message
     * that starts with the location of the cast.
     */
    private PSSVal castValue (PSSVal val) {
        if (val instanceof PSSIntVal || val instanceof PSSBoolVal)
            return val;
        if (val instanceof PSSStringVal)
            rejectString();
        PSSMessage.Error("PSS 3.1 Section 7.12.1", m_where
                + "only a numeric, Boolean or enumeration value can be cast to an integer type: '" + m_source + "'");
        return null;
    }

    /**
     * True when evalAt casts the operand at its own type rather than leave it to eval: a
     * literal that is not a string, or an operand whose first field is an integer field,
     * which includes an enum field (PSSIntInst and its subclasses), or a Boolean field.
     * The fields are found as eval finds them: the path of the operand is resolved
     * (getInsts), which runs its calls, subscripts and built-in methods.
     */
    private boolean castable (PSSInst var) {
        if (m_rhs_expression instanceof PSSPrimaryExpression)
            return !(((PSSPrimaryExpression) m_rhs_expression).m_val instanceof PSSStringVal);
        ArrayList<PSSInst> insts = m_rhs_expression.getInsts(var);
        return insts.size() > 0 && numericField(insts.get(0));
    }

    /** True for an integer field, an enum field among them, or a Boolean field. */
    private static boolean numericField (PSSInst inst) {
        return inst instanceof PSSIntInst || inst instanceof PSSBoolInst;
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
     * 8.7.2), then truncated to t. An operand of any other type (an enum, a Boolean, a
     * value held as given) is not typed: its value as eval of the cast takes it, Section
     * 7.12.1 a) and b), when it is an integer or a Boolean value, is taken as a value of
     * type t, truncated to it; any other value is returned as eval gives it. The result is
     * converted to p as an operand of type t; with a p that is not an integer type it is
     * the value at t.
     *
     * A path or a call is resolved once and its value is taken from the instance it
     * resolves to (see referenced), when that is an integer, an enum or a Boolean field;
     * any other operand of an integer or a Boolean type (Table 21) is evaluated once
     * without being resolved first. When castableByForm cannot decide, the operand has its
     * fields found before it is evaluated, so a call in it runs twice. A cast to a type
     * that is not an integer type evaluates as eval does; so does an operand that this
     * method does not cast (a path to a string or to a field of another kind): the operand
     * is then resolved a second time, by eval, with whatever that runs, before eval casts
     * its value or reports its error.
     */
    @Override
    public PSSVal evalAt (PSSInst scope, PSSExprType p) {
        PSSExprType t = selfType(scope);
        if (!t.isInt())
            return eval(scope);
        PSSExprType operand = m_rhs_expression.selfType(scope);
        PSSVal v;
        if (isReference()) {
            ArrayList<PSSInst> insts = m_rhs_expression.getInsts(scope);
            if (insts.size() == 0 || !numericField(insts.get(0)))
                return eval(scope);
            v = referenced(insts.get(0), scope);
            if (operand.isInt())
                v = PSSTyped.convert(v, operand, operand.assignTo(t));
            else
                v = convert(v);
        } else {
            Boolean form = castableByForm(scope);
            boolean cast = form != null ? form : castable(scope);
            if (!cast)
                return eval(scope);
            if (operand.isInt())
                v = m_rhs_expression.evalAt(scope, operand.assignTo(t));
            else
                v = convert(m_rhs_expression.eval(scope));
        }
        if (!(v instanceof PSSIntVal || v instanceof PSSBoolVal))
            return v;
        return PSSTyped.convert(PSSTypedArith.at(v.toBigInteger(), t), t, p);
    }

    /**
     * castable for an operand that is not a path or a call, decided from its form without
     * resolving it, or null when the form does not decide it. A literal is castable when
     * it is not a string. An operand of an integer or a Boolean type (PSS 3.1 Table 21),
     * such as {@code 1 + 2} or {@code s == "abc"}, has an integer or a Boolean value, so
     * it is castable whatever fields it reads. Otherwise the first field the operand reads
     * is that of its first path or call (see firstRead), when every node of the operand is
     * one whose order of reading is known (see known): with no path or call the operand
     * reads no field and is not castable; a first path or call of an integer or a Boolean
     * type resolves to such a field, so the operand is castable. A first path or call of
     * any other type leaves the question to the field it resolves to: null.
     */
    private Boolean castableByForm (PSSInst var) {
        if (m_rhs_expression instanceof PSSPrimaryExpression)
            return castable(var);
        PSSExprType self = m_rhs_expression.selfType(var);
        if (self.isInt() || self.isBool())
            return Boolean.TRUE;
        if (!known(m_rhs_expression))
            return null;
        PSSExpression first = firstRead(m_rhs_expression);
        if (first == null)
            return false;
        PSSExprType type = first.selfType(var);
        return type.isInt() || type.isBool() ? Boolean.TRUE : null;
    }

    /**
     * True when every node of e is a literal, a path, a call, an operator that
     * PSSLiterals.only lists, a left shift, a cast, or an 'in' whose right side is a
     * path or a call, with operands of these kinds. Each of these reads the fields of its
     * operands left to right and no other field.
     */
    private static boolean known (PSSExpression e) {
        return PSSLiterals.only(e, PSSCastExpression::knownNode);
    }

    /** The nodes that known accepts beyond those of PSSLiterals.only. */
    private static boolean knownNode (PSSExpression e) {
        if (isPathOrCall(e))
            return true;
        if (e.getClass() == PSSLeftShiftExpression.class)
            return known(((PSSLeftShiftExpression) e).m_left)
                    && known(((PSSLeftShiftExpression) e).m_right);
        if (isCast(e.getClass()))
            return known(((PSSCastExpression) e).m_rhs_expression);
        if (e.getClass() == PSSInExpression.class)
            return isPathOrCall(((PSSInExpression) e).m_right)
                    && known(((PSSInExpression) e).m_left);
        return false;
    }

    /**
     * The first path or call of e, an expression that known accepts, in the order its
     * fields are read; null when e reads no field. A literal, an open range list and a
     * value list literal read none, and so does the right side of an 'in' that is one.
     */
    private static PSSExpression firstRead (PSSExpression e) {
        if (isPathOrCall(e))
            return e;
        PSSExpression[] ops;
        if (isCast(e.getClass()))
            ops = new PSSExpression[] { ((PSSCastExpression) e).m_rhs_expression };
        else if (e.getClass() == PSSLeftShiftExpression.class)
            ops = new PSSExpression[] { ((PSSLeftShiftExpression) e).m_left,
                    ((PSSLeftShiftExpression) e).m_right };
        else if (e.getClass() == PSSInExpression.class)
            ops = new PSSExpression[] { ((PSSInExpression) e).m_left,
                    ((PSSInExpression) e).m_right };
        else
            ops = PSSLiterals.operands(e);
        if (ops == null)
            return null;
        for (PSSExpression op : ops) {
            PSSExpression first = firstRead(op);
            if (first != null)
                return first;
        }
        return null;
    }

    /** True for a path or a call. */
    private static boolean isPathOrCall (PSSExpression e) {
        return e instanceof PSSRefPathExpression || e instanceof PSSMemberPathElemExpression
                || e instanceof PSSFunctionCallExpression;
    }

    /**
     * The value of the operand, a path or a call (see isReference), taken from inst, the
     * instance it resolves to, as its eval takes it: for a path with a part-select, the
     * part-select of the value (see PSSRefPathExpression.valueOf).
     */
    private PSSVal referenced (PSSInst inst, PSSInst scope) {
        if (m_rhs_expression instanceof PSSRefPathExpression)
            return ((PSSRefPathExpression) m_rhs_expression).valueOf(inst, scope);
        return PSSMemberPathElemExpression.valueOf(inst);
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
     * own value and type. A Boolean value is 0 for false and 1 for true (7.12.1 b)),
     * represented as the casting type as the integer is: (int[1]) true is -1, as
     * (int[1]) 1 is.
     */
    private PSSVal convert (PSSVal val) {
        PSSVal res = val;
        if (val instanceof PSSIntVal) {
            res = new PSSIntVal(val.toBigInteger(), val.getTypeModel());
        } else if (val instanceof PSSBoolVal) {
            res = new PSSIntVal(val.toBigInteger());
        }
        res.setTypeModel(m_lhs_casting_type);
        return res;
    }

    @Override
    public String getText() {
        return "(" + m_lhs_casting_type.getText() + ")" + m_rhs_expression.getText();
    }
}
