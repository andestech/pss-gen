package pssgen.expr;

import java.util.List;
import java.util.function.Consumer;

import pssgen.inst.PSSInst;
import pssgen.value.PSSVal;

/**
 * The instances an expression reads, for the constraints that decide on comp alone
 * (PSS 3.1 Section 13.4.5, see PSSComponentRefInst.keepFeasible). Such a constraint is
 * taken out of the solve, so a constraint that reads a field the solve draws must never
 * be taken for one: the test is closed, and an expression it does not know is not one.
 *
 * Two parts make the test:
 * <ul>
 * <li>{@link #closed(PSSExpression)}: every node of the expression is of a kind on a
 * fixed list, whose evaluation reads instances only through the reference paths in
 * it, its operands, indexes and call arguments being of these kinds too.</li>
 * <li>{@link #evalObserved}: an evaluation that reports every instance a reference path
 * resolves to, each element of the path, the receiver of a method of a collection and
 * the paths of the indexes, call arguments and function bodies evaluated on the way.</li>
 * </ul>
 * A node outside the list may read an instance in its own way, so it makes the
 * expression not closed. In a closed expression, every value comes from an instance
 * that a path resolves to, or from inside one: a method of a collection reads its
 * receiver, and a function its arguments and the fields of its component.
 */
public final class PSSPathReads {

    /** the observer of evalObserved(), or null */
    private static Consumer<PSSInst> s_reads;

    private PSSPathReads() {
    }

    /**
     * Gives inst to the observer of the evaluation that runs, if any.
     *
     * @param inst an instance a reference path resolves to or reads through
     */
    static void seen(PSSInst inst) {
        if (s_reads != null && inst != null)
            s_reads.accept(inst);
    }

    /**
     * Evaluates x and calls reads with each instance seen on the way.
     *
     * @param x     the expression
     * @param var   the instance x is evaluated in
     * @param reads called with each instance read
     * @return the value of x
     */
    public static PSSVal evalObserved(PSSExpression x, PSSInst var, Consumer<PSSInst> reads) {
        Consumer<PSSInst> outer = s_reads;
        s_reads = reads;
        try {
            return x.eval(var);
        } finally {
            s_reads = outer;
        }
    }

    /**
     * True when every node of x is of a kind on the list: a literal, a unary, binary,
     * relational, logical or 'in' operator, a cast, an open range list, a reference
     * path, and a function call path. The kind matches by class, so a subclass is not
     * on the list. A path element with a slice is not on it.
     *
     * @param x the expression
     * @return true when x is closed
     */
    public static boolean closed(PSSExpression x) {
        if (x == null)
            return false;
        Class<?> k = x.getClass();
        if (k == PSSPrimaryExpression.class)
            return true;
        if (k == PSSUnaryMinusExpression.class)
            return closed(((PSSUnaryMinusExpression) x).m_exp);
        if (k == PSSBitwiseNotExpression.class)
            return closed(((PSSBitwiseNotExpression) x).m_exp);
        if (k == PSSLogicalNotExpression.class)
            return closed(((PSSLogicalNotExpression) x).m_exp);
        if (k == PSSCastExpression.class)
            return closed(((PSSCastExpression) x).m_rhs_expression);
        if (k == PSSAddExpression.class)
            return both(((PSSAddExpression) x).m_left, ((PSSAddExpression) x).m_right);
        if (k == PSSSubExpression.class)
            return both(((PSSSubExpression) x).m_left, ((PSSSubExpression) x).m_right);
        if (k == PSSMulExpression.class)
            return both(((PSSMulExpression) x).m_left, ((PSSMulExpression) x).m_right);
        if (k == PSSDivExpression.class)
            return both(((PSSDivExpression) x).m_left, ((PSSDivExpression) x).m_right);
        if (k == PSSModExpression.class)
            return both(((PSSModExpression) x).m_left, ((PSSModExpression) x).m_right);
        if (k == PSSLeftShiftExpression.class)
            return both(((PSSLeftShiftExpression) x).m_left, ((PSSLeftShiftExpression) x).m_right);
        if (k == PSSRightShiftExpression.class)
            return both(((PSSRightShiftExpression) x).m_left, ((PSSRightShiftExpression) x).m_right);
        if (k == PSSBitwiseAndExpression.class)
            return both(((PSSBitwiseAndExpression) x).m_left, ((PSSBitwiseAndExpression) x).m_right);
        if (k == PSSBitwiseOrExpression.class)
            return both(((PSSBitwiseOrExpression) x).m_left, ((PSSBitwiseOrExpression) x).m_right);
        if (k == PSSBitwiseXorExpression.class)
            return both(((PSSBitwiseXorExpression) x).m_left, ((PSSBitwiseXorExpression) x).m_right);
        if (k == PSSLogicalAndExpression.class)
            return both(((PSSLogicalAndExpression) x).m_left, ((PSSLogicalAndExpression) x).m_right);
        if (k == PSSLogicalOrExpression.class)
            return both(((PSSLogicalOrExpression) x).m_left, ((PSSLogicalOrExpression) x).m_right);
        if (k == PSSLessThanExpression.class)
            return both(((PSSLessThanExpression) x).m_left, ((PSSLessThanExpression) x).m_right);
        if (k == PSSLessEqualExpression.class)
            return both(((PSSLessEqualExpression) x).m_left, ((PSSLessEqualExpression) x).m_right);
        if (k == PSSGreaterThanExpression.class)
            return both(((PSSGreaterThanExpression) x).m_left, ((PSSGreaterThanExpression) x).m_right);
        if (k == PSSGreaterEqualExpression.class)
            return both(((PSSGreaterEqualExpression) x).m_left, ((PSSGreaterEqualExpression) x).m_right);
        if (k == PSSEqualExpression.class)
            return both(((PSSEqualExpression) x).m_left, ((PSSEqualExpression) x).m_right);
        if (k == PSSNotEqualExpression.class)
            return both(((PSSNotEqualExpression) x).m_left, ((PSSNotEqualExpression) x).m_right);
        if (k == PSSInExpression.class)
            return both(((PSSInExpression) x).m_left, ((PSSInExpression) x).m_right);
        if (k == PSSOpenRangeListExpression.class) {
            for (PSSOpenRangeValueExpression v : ((PSSOpenRangeListExpression) x).getList()) {
                if (v == null || v.getClass() != PSSOpenRangeValueExpression.class || !closed(v.m_begin)
                        || (v.m_end != null && !closed(v.m_end)))
                    return false;
            }
            return true;
        }
        if (k == PSSRefPathExpression.class) {
            PSSRefPathExpression p = (PSSRefPathExpression) x;
            return (p.getBitSliceFrom() == null || closed(p.getBitSliceFrom()))
                    && (p.getBitSliceTo() == null || closed(p.getBitSliceTo())) && closedPath(p.getRefPath());
        }
        if (k == PSSFunctionCallExpression.class)
            return closedPath(((PSSFunctionCallExpression) x).m_path);
        if (k == PSSMemberPathElemExpression.class)
            return closedPath((PSSMemberPathElemExpression) x);
        return false;
    }

    private static boolean both(PSSExpression left, PSSExpression right) {
        return closed(left) && closed(right);
    }

    /** True when each element of the path from its first one has closed indexes and arguments, and no slice. */
    private static boolean closedPath(PSSMemberPathElemExpression path) {
        if (path == null || path.getClass() != PSSMemberPathElemExpression.class)
            return false;
        PSSMemberPathElemExpression e = path;
        while (e.m_parent != null)
            e = e.m_parent;
        for (; e != null; e = e.m_child) {
            if (e.sliced() || (e.index() != null && !closed(e.index())))
                return false;
            List<PSSExpression> args = e.m_function_parameter_list;
            if (args != null) {
                for (PSSExpression a : args) {
                    if (!closed(a))
                        return false;
                }
            }
        }
        return true;
    }
}
