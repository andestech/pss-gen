package pssgen.expr;

/**
 * The test of an expression built of literals and operators only, such as the size of
 * the array type {@code array<int, 2 + 1>}, as opposed to one that names something, such
 * as {@code array<int, N>}. Such an expression has its value without a context: it is
 * evaluated with none.
 *
 * The test is closed: every node of the expression is of a kind on a fixed list, whose
 * evaluation reads neither its context nor an instance when its operands do not. A node
 * of any other kind, such as a reference path, a function call, or a kind this list does
 * not know, makes the expression not one. The kind matches by class, so a subclass is not
 * on the list. The test looks at the nodes only and evaluates nothing.
 */
public final class PSSLiterals {

    private PSSLiterals() {
    }

    /**
     * True when every node of x is a literal or an operator on the list, with operands of
     * these kinds: a unary '-', '~' or '!'; a binary '+', '-', '*', '/', '%', '>>', '&',
     * '|', '^', '&&', '||', '<', '<=', '>', '>=', '==' or '!='; an 'in' with an open range
     * list or a value list literal on its right; a value list literal; and a cast of a
     * literal. The left shift '<<' is not on the list: its evaluation reads the run of its
     * context for the log. Nor is the power operator '**': it is a PSSBinaryExpression,
     * which has no evaluation. Nor is a cast of another operand: its evaluation checks
     * the type of the first instance the operand reads, and stops when the operand reads
     * none.
     *
     * @param x the expression
     * @return true when x is built of literals and operators only
     */
    public static boolean only(PSSExpression x) {
        if (x == null)
            return false;
        Class<?> k = x.getClass();
        if (k == PSSPrimaryExpression.class)
            return true;
        if (k == PSSUnaryMinusExpression.class)
            return only(((PSSUnaryMinusExpression) x).m_exp);
        if (k == PSSBitwiseNotExpression.class)
            return only(((PSSBitwiseNotExpression) x).m_exp);
        if (k == PSSLogicalNotExpression.class)
            return only(((PSSLogicalNotExpression) x).m_exp);
        if (k == PSSCastExpression.class)
            return ((PSSCastExpression) x).m_rhs_expression != null
                    && ((PSSCastExpression) x).m_rhs_expression.getClass() == PSSPrimaryExpression.class;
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
        if (k == PSSInExpression.class) {
            PSSExpression right = ((PSSInExpression) x).m_right;
            return right != null && (right.getClass() == PSSOpenRangeListExpression.class
                    || right.getClass() == PSSAggregateExpression.class) && both(((PSSInExpression) x).m_left, right);
        }
        if (k == PSSOpenRangeListExpression.class) {
            for (PSSOpenRangeValueExpression v : ((PSSOpenRangeListExpression) x).getList()) {
                if (v == null || v.getClass() != PSSOpenRangeValueExpression.class || !only(v.m_begin)
                        || (v.m_end != null && !only(v.m_end)))
                    return false;
            }
            return true;
        }
        if (k == PSSAggregateExpression.class) {
            for (PSSExpression e : ((PSSAggregateExpression) x).getList()) {
                if (!only(e))
                    return false;
            }
            return true;
        }
        return false;
    }

    private static boolean both(PSSExpression left, PSSExpression right) {
        return only(left) && only(right);
    }
}
