package pssgen.expr;

import java.util.function.Predicate;

import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;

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
 * on the list, but for the nodes a comparison places (PSSComparisonContext): its number
 * and its cast are a literal and a cast for this test, and its operator node is the
 * operator in it. The test looks at the nodes only and evaluates nothing.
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
        return only(x, e -> false);
    }

    /**
     * As only(x), where a node that leaf accepts is also on the list, with no operands.
     *
     * @param x    the expression
     * @param leaf the test of the further kinds of leaf
     * @return true when x is built of literals, operators and leaves leaf accepts only
     */
    static boolean only(PSSExpression x, Predicate<PSSExpression> leaf) {
        if (x == null)
            return false;
        if (leaf.test(x))
            return true;
        Class<?> k = x.getClass();
        if (k == PSSPrimaryExpression.class || k == PSSSignedNumberExpression.class)
            return true;
        if (PSSCastExpression.isCast(k)) {
            // A cast to a type whose width names a constant reads that constant.
            PSSModel type = ((PSSCastExpression) x).m_lhs_casting_type;
            return !(type instanceof PSSIntModel && ((PSSIntModel) type).isPending())
                    && ((PSSCastExpression) x).m_rhs_expression != null
                    && ((PSSCastExpression) x).m_rhs_expression.getClass() == PSSPrimaryExpression.class;
        }
        if (k == PSSInExpression.class) {
            PSSExpression right = ((PSSInExpression) x).m_right;
            return right != null && (right.getClass() == PSSOpenRangeListExpression.class
                    || right.getClass() == PSSAggregateExpression.class)
                    && only(((PSSInExpression) x).m_left, leaf) && only(right, leaf);
        }
        if (k == PSSOpenRangeListExpression.class) {
            for (PSSOpenRangeValueExpression v : ((PSSOpenRangeListExpression) x).getList()) {
                if (v == null || v.getClass() != PSSOpenRangeValueExpression.class
                        || !only(v.m_begin, leaf) || (v.m_end != null && !only(v.m_end, leaf)))
                    return false;
            }
            return true;
        }
        if (k == PSSAggregateExpression.class) {
            for (PSSExpression e : ((PSSAggregateExpression) x).getList()) {
                if (!only(e, leaf))
                    return false;
            }
            return true;
        }
        if (k == PSSComparedOperationExpression.class)
            return only(((PSSComparedOperationExpression) x).m_operation, leaf);
        PSSExpression[] ops = operands(x);
        if (ops == null)
            return false;
        for (PSSExpression op : ops) {
            if (!only(op, leaf))
                return false;
        }
        return true;
    }

    /**
     * The operands of x, left to right, when x is one of the unary and binary operators
     * that only lists; null for any other node. Each of these operators reads the fields
     * of its operands in this order (getInsts).
     *
     * @param x the expression
     * @return the operands, or null
     */
    static PSSExpression[] operands(PSSExpression x) {
        Class<?> k = x.getClass();
        if (k == PSSUnaryMinusExpression.class)
            return new PSSExpression[] { ((PSSUnaryMinusExpression) x).m_exp };
        if (k == PSSBitwiseNotExpression.class)
            return new PSSExpression[] { ((PSSBitwiseNotExpression) x).m_exp };
        if (k == PSSLogicalNotExpression.class)
            return new PSSExpression[] { ((PSSLogicalNotExpression) x).m_exp };
        if (k == PSSAddExpression.class)
            return pair(((PSSAddExpression) x).m_left, ((PSSAddExpression) x).m_right);
        if (k == PSSSubExpression.class)
            return pair(((PSSSubExpression) x).m_left, ((PSSSubExpression) x).m_right);
        if (k == PSSMulExpression.class)
            return pair(((PSSMulExpression) x).m_left, ((PSSMulExpression) x).m_right);
        if (k == PSSDivExpression.class)
            return pair(((PSSDivExpression) x).m_left, ((PSSDivExpression) x).m_right);
        if (k == PSSModExpression.class)
            return pair(((PSSModExpression) x).m_left, ((PSSModExpression) x).m_right);
        if (k == PSSRightShiftExpression.class) {
            PSSRightShiftExpression b = (PSSRightShiftExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSBitwiseAndExpression.class) {
            PSSBitwiseAndExpression b = (PSSBitwiseAndExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSBitwiseOrExpression.class) {
            PSSBitwiseOrExpression b = (PSSBitwiseOrExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSBitwiseXorExpression.class) {
            PSSBitwiseXorExpression b = (PSSBitwiseXorExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSLogicalAndExpression.class) {
            PSSLogicalAndExpression b = (PSSLogicalAndExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSLogicalOrExpression.class) {
            PSSLogicalOrExpression b = (PSSLogicalOrExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSLessThanExpression.class) {
            PSSLessThanExpression b = (PSSLessThanExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSLessEqualExpression.class) {
            PSSLessEqualExpression b = (PSSLessEqualExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSGreaterThanExpression.class) {
            PSSGreaterThanExpression b = (PSSGreaterThanExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSGreaterEqualExpression.class) {
            PSSGreaterEqualExpression b = (PSSGreaterEqualExpression) x;
            return pair(b.m_left, b.m_right);
        }
        if (k == PSSEqualExpression.class)
            return pair(((PSSEqualExpression) x).m_left, ((PSSEqualExpression) x).m_right);
        if (k == PSSNotEqualExpression.class) {
            PSSNotEqualExpression b = (PSSNotEqualExpression) x;
            return pair(b.m_left, b.m_right);
        }
        return null;
    }

    private static PSSExpression[] pair(PSSExpression left, PSSExpression right) {
        return new PSSExpression[] { left, right };
    }
}
