package pssgen.expr;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import pssgen.inst.PSSIScalarInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSMapInst;
import pssgen.inst.PSSSetInst;
import pssgen.util.PSSException;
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

    /** true while resolve() runs */
    private static boolean s_resolving;

    /** Ends a resolution of resolve() that would create an instance or a value. */
    private static final class Unresolved extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unresolved() {
            super(null, null, false, false);
        }
    }

    private PSSPathReads() {
    }

    /**
     * The instances the path p resolves to in var, or null when it indexes a map or a
     * set, or reads a static constant not yet read in the run: the index of a map is an
     * error for a missing key, or adds its element as the target of an assignment (PSS
     * 3.1 Section 7.9.4), a set has no index operator (Section 7.9.5.1), and a static
     * constant takes its value from its initializer when it is first read. The
     * resolution ends before such a step, so it creates nothing and reports nothing.
     *
     * @param p   a reference path
     * @param var the instance p is resolved in
     * @return the instances, or null
     */
    public static List<PSSInst> resolve(PSSExpression p, PSSInst var) {
        boolean outer = s_resolving;
        s_resolving = true;
        try {
            return p.getInsts(var);
        } catch (Unresolved e) {
            return null;
        } finally {
            s_resolving = outer;
        }
    }

    /**
     * The instance that the first name of the path p, a path that paths() gives, names
     * in var, without following a reference and without resolving the rest of the path,
     * which may traverse the action handle it reads (Section 13.4.8). Null when p is
     * qualified or starts with a call, when the name names no instance, and when its
     * resolution would create an instance or a value, as in resolve().
     *
     * @param p   a reference path
     * @param var the instance p is used in
     * @return the instance, or null
     */
    public static PSSInst first(PSSExpression p, PSSInst var) {
        boolean outer = s_resolving;
        s_resolving = true;
        try {
            if (p instanceof PSSRefPathExpression)
                return ((PSSRefPathExpression) p).firstInstance(var);
            if (p instanceof PSSMemberPathElemExpression)
                return ((PSSMemberPathElemExpression) p).firstInstance(var);
            return null;
        } catch (Unresolved e) {
            return null;
        } finally {
            s_resolving = outer;
        }
    }

    /**
     * The instance that p, a path qualified by a type or a package such as E::A or
     * pkg::C, names in var, as resolve() resolves it: null when p is not so qualified,
     * names more or less than one instance, or its resolution would create an instance
     * or a value or stops with an error, which the evaluation of p reports.
     *
     * @param p   a reference path
     * @param var the instance p is used in
     * @return the instance, or null
     */
    public static PSSInst qualifiedConstant(PSSExpression p, PSSInst var) {
        if (!(p instanceof PSSRefPathExpression) || !((PSSRefPathExpression) p).isTypeQualified())
            return null;
        try {
            List<PSSInst> insts = resolve(p, var);
            return insts != null && insts.size() == 1 ? insts.get(0) : null;
        } catch (PSSException e) {
            return null;
        }
    }

    /** True while resolve() runs: a step that would create an instance or a value ends it. */
    static boolean resolving() {
        return s_resolving;
    }

    /**
     * Called before an index selects an element of map, and before a static constant
     * takes its value: under resolve(), that step ends the resolution.
     *
     * @param map the indexed instance, or null for a static constant
     */
    public static void creating(PSSInst map) {
        if (s_resolving && (map == null || map instanceof PSSMapInst || map instanceof PSSSetInst))
            throw new Unresolved();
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
     * Runs run and calls reads with each instance that an evaluation of a reference path
     * sees on the way, as evalObserved does for one expression.
     *
     * @param run   the evaluation, as the check of a constraint
     * @param reads called with each instance read
     */
    public static void observe(Runnable run, Consumer<PSSInst> reads) {
        Consumer<PSSInst> outer = s_reads;
        s_reads = reads;
        try {
            run.run();
        } finally {
            s_reads = outer;
        }
    }

    /**
     * True when every node of x is of a kind on the list: a literal, null included, a unary, binary,
     * relational, logical or 'in' operator, a cast, an open range list, a reference
     * path, and a function call path. A domain bound (PSSDomainBoundExpression) is closed
     * when the bound in it is: its evaluation reads what the bound reads. The kind matches
     * by class, so a subclass is not on the list, but for the nodes a comparison places
     * (PSSComparisonContext), which read what the literal, the cast, the path and the
     * operator in them read. A path element with a slice is not on it.
     *
     * @param x the expression
     * @return true when x is closed
     */
    public static boolean closed(PSSExpression x) {
        return walk(x, null);
    }

    /**
     * The reference paths of x: each path in x as written, also those in its indexes and
     * bit-slice bounds, outer paths before the paths in their indexes. An evaluation of x
     * reads instances only through them, whichever operands it evaluates: both operands
     * of a logical operator are walked. Null when x is not closed, or when a path in it
     * calls a function or a method, whose evaluation may read what no path in x names.
     *
     * @param x the expression
     * @return the paths, or null
     */
    public static List<PSSExpression> paths(PSSExpression x) {
        List<PSSExpression> out = new ArrayList<PSSExpression>();
        return walk(x, out) ? out : null;
    }

    /**
     * The paths of paths(x) whose value an operator takes by its bits: an operand of '%',
     * '&lt;&lt;', '&gt;&gt;', '&amp;', '|', '^' or '~', or part of one, and a path with a
     * part-select. The paths in their indexes and bounds are not, as an index is read as
     * a number. Null when paths(x) is.
     *
     * @param x the expression
     * @return the paths, or null
     */
    public static List<PSSExpression> bitPaths(PSSExpression x) {
        List<PSSExpression> bits = new ArrayList<PSSExpression>();
        return walk(x, new ArrayList<PSSExpression>(), bits, false) ? bits : null;
    }

    /**
     * True when the indexes of the path p, a path that paths() gives, read no variable:
     * each is a linear form with no term (PSSLinear), so p names the same instance
     * whatever is drawn.
     *
     * @param p          a path of paths()
     * @param scope      the instance p is evaluated in
     * @param isVariable the fields a solver draws
     * @return whether p names one instance
     */
    public static boolean fixedIndexes(PSSExpression p, PSSInst scope, Predicate<PSSInst> isVariable) {
        PSSMemberPathElemExpression e = p instanceof PSSRefPathExpression ? ((PSSRefPathExpression) p).getRefPath()
                : (PSSMemberPathElemExpression) p;
        while (e.m_parent != null)
            e = e.m_parent;
        return e.namesOneInstance(scope, isVariable);
    }

    /** closed(x), and with out not null, the paths of x added to out, calls rejected. */
    private static boolean walk(PSSExpression x, List<PSSExpression> out) {
        return walk(x, out, null, false);
    }

    /**
     * walk(x, out), and with bits not null, the paths of x that a bit-level operator reads
     * added to bits too (see bitPaths).
     *
     * @param under whether x is an operand of a bit-level operator, or part of one
     */
    private static boolean walk(PSSExpression x, List<PSSExpression> out, List<PSSExpression> bits, boolean under) {
        if (x == null)
            return false;
        Class<?> k = x.getClass();
        if (k == PSSPrimaryExpression.class || k == PSSSignedNumberExpression.class || k == PSSNullExpression.class)
            return true;
        if (k == PSSDomainBoundExpression.class)
            return walk(((PSSDomainBoundExpression) x).bound(), out, bits, under);
        if (k == PSSComparedOperationExpression.class)
            return walk(((PSSComparedOperationExpression) x).m_operation, out, bits, under);
        if (k == PSSUnaryMinusExpression.class)
            return walk(((PSSUnaryMinusExpression) x).m_exp, out, bits, under);
        if (k == PSSBitwiseNotExpression.class)
            return walk(((PSSBitwiseNotExpression) x).m_exp, out, bits, true);
        if (k == PSSLogicalNotExpression.class)
            return walk(((PSSLogicalNotExpression) x).m_exp, out, bits, under);
        if (PSSCastExpression.isCast(k))
            return walk(((PSSCastExpression) x).m_rhs_expression, out, bits, under);
        if (k == PSSAddExpression.class)
            return both(((PSSAddExpression) x).m_left, ((PSSAddExpression) x).m_right, out, bits, under);
        if (k == PSSSubExpression.class)
            return both(((PSSSubExpression) x).m_left, ((PSSSubExpression) x).m_right, out, bits, under);
        if (k == PSSMulExpression.class)
            return both(((PSSMulExpression) x).m_left, ((PSSMulExpression) x).m_right, out, bits, under);
        if (k == PSSDivExpression.class)
            return both(((PSSDivExpression) x).m_left, ((PSSDivExpression) x).m_right, out, bits, under);
        if (k == PSSModExpression.class)
            return both(((PSSModExpression) x).m_left, ((PSSModExpression) x).m_right, out, bits, true);
        if (k == PSSLeftShiftExpression.class)
            return both(((PSSLeftShiftExpression) x).m_left, ((PSSLeftShiftExpression) x).m_right, out, bits, true);
        if (k == PSSRightShiftExpression.class)
            return both(((PSSRightShiftExpression) x).m_left, ((PSSRightShiftExpression) x).m_right, out, bits, true);
        if (k == PSSBitwiseAndExpression.class)
            return both(((PSSBitwiseAndExpression) x).m_left, ((PSSBitwiseAndExpression) x).m_right, out, bits, true);
        if (k == PSSBitwiseOrExpression.class)
            return both(((PSSBitwiseOrExpression) x).m_left, ((PSSBitwiseOrExpression) x).m_right, out, bits, true);
        if (k == PSSBitwiseXorExpression.class)
            return both(((PSSBitwiseXorExpression) x).m_left, ((PSSBitwiseXorExpression) x).m_right, out, bits, true);
        if (k == PSSLogicalAndExpression.class)
            return both(((PSSLogicalAndExpression) x).m_left, ((PSSLogicalAndExpression) x).m_right, out, bits, under);
        if (k == PSSLogicalOrExpression.class)
            return both(((PSSLogicalOrExpression) x).m_left, ((PSSLogicalOrExpression) x).m_right, out, bits, under);
        if (k == PSSLessThanExpression.class)
            return both(((PSSLessThanExpression) x).m_left, ((PSSLessThanExpression) x).m_right, out, bits, under);
        if (k == PSSLessEqualExpression.class)
            return both(((PSSLessEqualExpression) x).m_left, ((PSSLessEqualExpression) x).m_right, out, bits, under);
        if (k == PSSGreaterThanExpression.class)
            return both(((PSSGreaterThanExpression) x).m_left, ((PSSGreaterThanExpression) x).m_right, out, bits, under);
        if (k == PSSGreaterEqualExpression.class)
            return both(((PSSGreaterEqualExpression) x).m_left, ((PSSGreaterEqualExpression) x).m_right, out, bits, under);
        if (k == PSSEqualExpression.class)
            return both(((PSSEqualExpression) x).m_left, ((PSSEqualExpression) x).m_right, out, bits, under);
        if (k == PSSNotEqualExpression.class)
            return both(((PSSNotEqualExpression) x).m_left, ((PSSNotEqualExpression) x).m_right, out, bits, under);
        if (k == PSSInExpression.class)
            return both(((PSSInExpression) x).m_left, ((PSSInExpression) x).m_right, out, bits, under);
        if (k == PSSOpenRangeListExpression.class) {
            for (PSSOpenRangeValueExpression v : ((PSSOpenRangeListExpression) x).getList()) {
                if (v == null || v.getClass() != PSSOpenRangeValueExpression.class || !walk(v.m_begin, out, bits, under)
                        || (v.m_end != null && !walk(v.m_end, out, bits, under)))
                    return false;
            }
            return true;
        }
        if (k == PSSRefPathExpression.class || k == PSSComparedPathExpression.class) {
            PSSRefPathExpression p = (PSSRefPathExpression) x;
            if (out != null)
                out.add(p);
            if (bits != null && (under || p.getBitSliceFrom() != null))
                bits.add(p);
            return (p.getBitSliceFrom() == null || walk(p.getBitSliceFrom(), out, bits, false))
                    && (p.getBitSliceTo() == null || walk(p.getBitSliceTo(), out, bits, false))
                    && closedPath(p.getRefPath(), out, bits);
        }
        if (k == PSSFunctionCallExpression.class)
            return out == null && closedPath(((PSSFunctionCallExpression) x).m_path, null);
        if (k == PSSMemberPathElemExpression.class) {
            if (out != null)
                out.add(x);
            if (bits != null && under)
                bits.add(x);
            return closedPath((PSSMemberPathElemExpression) x, out, bits);
        }
        return false;
    }

    private static boolean both(PSSExpression left, PSSExpression right, List<PSSExpression> out,
            List<PSSExpression> bits, boolean under) {
        return walk(left, out, bits, under) && walk(right, out, bits, under);
    }

    /**
     * True when each element of the path from its first one has closed indexes and
     * arguments, and no slice; with out not null, the paths of its indexes are added to
     * out, and an element with arguments makes it false.
     */
    private static boolean closedPath(PSSMemberPathElemExpression path, List<PSSExpression> out) {
        return closedPath(path, out, null);
    }

    /** closedPath(path, out), the paths of the indexes walked with bits as by walk. */
    private static boolean closedPath(PSSMemberPathElemExpression path, List<PSSExpression> out,
            List<PSSExpression> bits) {
        if (path == null || path.getClass() != PSSMemberPathElemExpression.class)
            return false;
        PSSMemberPathElemExpression e = path;
        while (e.m_parent != null)
            e = e.m_parent;
        for (; e != null; e = e.m_child) {
            if (e.sliced())
                return false;
            for (PSSExpression index : e.indexes()) {
                if (!walk(index, out, bits, false))
                    return false;
            }
            List<PSSExpression> args = e.m_function_parameter_list;
            if (args != null && out != null)
                return false;
            if (args != null) {
                for (PSSExpression a : args) {
                    if (!closed(a))
                        return false;
                }
            }
        }
        return true;
    }

    /**
     * True when x, evaluated in var, may read a random field: x is not closed, or an
     * evaluation of it reads a scalar that is random.
     *
     * @param x   an expression
     * @param var the instance x is evaluated in
     * @return whether x may read a random field
     */
    public static boolean readsRandom(PSSExpression x, PSSInst var) {
        if (!closed(x))
            return true;
        boolean[] random = { false };
        evalObserved(x, var, i -> random[0] |= i instanceof PSSIScalarInst && i.isRandomable());
        return random[0];
    }
}
