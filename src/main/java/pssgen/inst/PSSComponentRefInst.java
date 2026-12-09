package pssgen.inst;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPathReads;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSTypeCategory;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSExpressionConstraint;
import pssgen.solver.PSSHandleComp;
import pssgen.solver.PSSRefDomain;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;

/**
 * A @{code PSSComponentRefInst} is a reference to another component instance.
 * For example, "comp" used in an action is a reference to a component instance.
 * <p>
 * The comp of an action is its component context. PSS 3.1 Section 11.3.1.1 f): when
 * the action is traversed, the context "will be randomly chosen from the instantiated
 * components of the correct type in the component subtree, starting with the
 * component context of the action containing the activity in which it is traversed";
 * Section 13.4.5: the choice satisfies the constraints where comp occurs. The
 * candidates are those instances, in declaration order, elements of component arrays
 * in index order (see {@link #collect}).
 * <p>
 * {@link #chooseContext()} puts the candidates in a random order when the traversal
 * starts; the context is the first of that order, so field initializers and pre_solve
 * read it. During a solve the context is fixed: {@code comp.x} is a constant there, as
 * it is with one candidate. A candidate is given up only before or after a whole solve:
 * when a constraint that reads comp and no field that the solve draws is false for it
 * ({@link #keepFeasible}), or when the solve under it fails ({@link #abandon}). The next
 * candidate of the order then becomes the context. The context taken is so the first
 * feasible candidate of a uniform order: a uniform choice among the feasible ones.
 * <p>
 * With one candidate, or none, no random value is drawn for comp and no constraint is
 * taken out of the solve, so the random sequence and the messages of such a traversal
 * do not depend on comp.
 */
public class PSSComponentRefInst extends PSSRefInst {

    /** the domain that the constraints of the solve give; null when they give none */
    PSSRefDomain m_domain;

    /** the candidates in declaration order; null until chooseContext() */
    private List<PSSComponentInst> m_candidates;

    /** the candidates in the random order of the traversal, less those given up; the first is the context */
    private List<PSSComponentInst> m_left;

    /** the candidates that a constraint on comp alone excludes (see keepFeasible()) */
    private List<PSSComponentInst> m_excluded;

    /** the first failure of a solve under a candidate that is UNSUPPORTED (see abandon()); null without one */
    private PSSException m_unsupported;

    /** the constraints on comp alone, in the order of the solve; null until keepFeasible() */
    private List<Filter> m_filters;

    /** A constraint that decides on comp alone, with the instance it belongs to. */
    private static final class Filter {
        final PSSConstraint constraint;
        final PSSInst item;

        Filter(PSSConstraint constraint, PSSInst item) {
            this.constraint = constraint;
            this.item = item;
        }
    }

    /** the context the candidates are searched from: S of Section 11.3.1.1 f) */
    private PSSInst m_start;

    /** the instance comp keeps when there is no candidate (see fallback()); null otherwise */
    private PSSInst m_fallback;

    /** true when code outside this class read the reference since it was last cleared */
    private boolean m_read;

    /** true when the field initializers or pre_solve of the traversal read comp (see beginSolve()) */
    private boolean m_read_before_solve;

    /** the first candidate of the order of the traversal, the context of its pre_solve; null without one */
    private PSSComponentInst m_first;

    /**
     * Constructs this reference.
     *
     * @param id        the identify of this reference
     * @param type_decl the model of this reference
     */
    public PSSComponentRefInst(String id) {
        super(id, new PSSRefModel(PSSTypeCategory.COMPONENT));
        m_domain = null;
    }

    /** The action this comp belongs to, or null for a reference that is no comp of an action. */
    private PSSActionInst action() {
        return getParent() instanceof PSSActionInst ? (PSSActionInst) getParent() : null;
    }

    /**
     * The component type of the action that comp belongs to: the static type of comp
     * (PSS 3.1 Section 9.1.5).
     *
     * @param action an action
     * @return the component type, or null when the action is declared in no component
     */
    public static PSSComponentModel contextType(PSSActionInst action) {
        PSSModel type = action.getTypeDecl().getParent();
        return type instanceof PSSComponentModel ? (PSSComponentModel) type : null;
    }

    /**
     * The context S that the candidates of action are searched from: the component
     * context of the action whose activity traverses it, or the root component
     * instance for the root action. An action in a handle array is held by the array,
     * which the containing action holds, so the walk goes through containers.
     * An inferred action has no container; its context is searched from that of the
     * action whose activity the inference completes (a PSSGen interpretation: Section
     * 14.2 ties inferred actions to pool bindings, which PSSGen does not have).
     *
     * @param action an action
     * @return the context, or null when none is found
     */
    static PSSInst contextStart(PSSActionInst action) {
        for (PSSInst c = action.getContainer(); c != null; c = c.getContainer()) {
            if (c instanceof PSSActionInst)
                return ((PSSActionInst) c).comp().context();
            if (c instanceof PSSComponentInst)
                return c;
        }
        PSSActionInst inferring = action.getInferringAction();
        return inferring != null ? inferring.comp().context() : null;
    }

    /**
     * The instance comp refers to, read by this class or by a candidate search: a read
     * that is not a read of a constraint (see m_read). Before the traversal it is the
     * instance the traversal would choose without a random value, and nothing is kept.
     */
    private PSSInst context() {
        if (m_ref != null)
            return m_ref.getInst();
        Search s = search();
        return s.candidates.isEmpty() ? s.fallback : s.candidates.get(0);
    }

    /** The candidates of a traversal of the action and the fallback when there is none. */
    private static final class Search {
        final PSSComponentModel type;
        final PSSInst start;
        final List<PSSComponentInst> candidates;
        final PSSInst fallback;

        Search(PSSActionInst action) {
            type = action == null ? null : contextType(action);
            start = action == null ? null : contextStart(action);
            candidates = collect(start, type);
            fallback = candidates.isEmpty() ? fallback(start, type) : null;
        }
    }

    /** The search a traversal of the action would make at this point; nothing is kept or drawn. */
    private Search search() {
        return new Search(action());
    }

    /**
     * The candidates of a type under start: start itself when it is of that type, then,
     * in declaration order, each component instance below it of that type, depth first,
     * the elements of a component array in index order. The type matches by identity,
     * as component inheritance is not supported. Only component instances and arrays
     * of them are visited, so a field of a component reference type (Section 7.10.1)
     * is never a candidate.
     *
     * @param start the context to search from, or null
     * @param type  the component type
     * @return the candidates
     */
    static List<PSSComponentInst> collect(PSSInst start, PSSModel type) {
        List<PSSComponentInst> res = new ArrayList<PSSComponentInst>();
        if (start != null && type != null)
            visit(start, type, res);
        return res;
    }

    private static void visit(PSSInst inst, PSSModel type, List<PSSComponentInst> res) {
        if (inst instanceof PSSComponentInst) {
            if (inst.getTypeModel() == type)
                res.add((PSSComponentInst) inst);
            for (PSSInst child : inst.getInsts())
                visit(child, type, res);
        } else if (inst instanceof PSSArrayInst) {
            List<PSSInst> elems = ((PSSArrayInst) inst).elements();
            if (!elems.isEmpty() && (elems.get(0) instanceof PSSComponentInst || elems.get(0) instanceof PSSArrayInst)) {
                for (PSSInst e : elems)
                    visit(e, type, res);
            }
        }
    }

    /**
     * The instance comp takes when start has no candidate (a PSSGen extension, which
     * Section 9.1.5 makes illegal: "Only actions defined in the scope of instantiated
     * components can legally participate in a scenario"): the first instance of the
     * type that a walk of the component fields from the root finds, depth first in
     * declaration order, without entering component arrays; when there is none, the
     * first element of a component array of the type; else the root. It lets
     * components serve as namespaces of actions and draws no random value, so the
     * instance does not depend on the seed.
     *
     * @param start the context the candidates were searched from
     * @param type  the component type
     * @return the instance, or null when there is no component tree
     */
    static PSSInst fallback(PSSInst start, PSSModel type) {
        if (start == null)
            return null;
        PSSInst root = start;
        while (root.getContainer() != null)
            root = root.getContainer();
        if (!(root instanceof PSSComponentInst))
            return null;
        PSSInst field = root.getTypeModel() == type ? root : firstField(root, type);
        if (field != null)
            return field;
        List<PSSComponentInst> found = collect(root, type);
        return found.isEmpty() ? root : found.get(0);
    }

    /** The first component field of type below comp, depth first, without entering arrays. */
    private static PSSInst firstField(PSSInst comp, PSSModel type) {
        for (PSSInst child : comp.getInsts()) {
            if (child instanceof PSSComponentInst) {
                if (child.getTypeModel() == type)
                    return child;
                PSSInst found = firstField(child, type);
                if (found != null)
                    return found;
            }
        }
        return null;
    }

    /**
     * The candidates in a uniform random order: element i is drawn from those not yet
     * placed. This is the only place where comp draws random values, and one candidate
     * draws none. The first draw picks the first element from all candidates, so the
     * context does not depend on how many further draws the order takes.
     */
    private List<PSSComponentInst> order(List<PSSComponentInst> list) {
        List<PSSComponentInst> res = new ArrayList<PSSComponentInst>(list);
        for (int i = 0; i + 1 < res.size(); i++)
            Collections.swap(res, i, run().random().nextInt(i, res.size() - 1));
        return res;
    }

    /**
     * Chooses the component context when the action is traversed (Section 11.3.1.1
     * f)): puts the candidates in a random order and takes the first, or keeps the
     * fallback when there is none. A domain that the solve of another action left is
     * not used.
     */
    public void chooseContext() {
        Search s = search();
        m_domain = null;
        m_read = false;
        m_filters = null;
        m_excluded = new ArrayList<PSSComponentInst>();
        m_unsupported = null;
        m_start = s.start;
        m_candidates = s.candidates;
        m_fallback = s.fallback;
        m_left = order(m_candidates);
        m_first = m_left.isEmpty() ? null : m_left.get(0);
        m_read_before_solve = false;
        if (m_candidates.isEmpty()) {
            setReference(m_fallback);
            return;
        }
        setReference(m_left.get(0));
        if (m_candidates.size() > 1)
            run().log().Info("comp of '" + s.type.getId() + "::" + getParent().getType() + "': "
                    + m_ref.getInst().componentPath() + " of " + m_candidates.size() + " instances of '"
                    + s.type.getId() + "' under '" + m_start.componentPath() + "'");
    }

    /**
     * The candidates of the traversal, in declaration order.
     *
     * @return the candidates; empty before the traversal and when there is none
     */
    public List<PSSComponentInst> candidates() {
        return m_candidates == null ? Collections.<PSSComponentInst>emptyList()
                : Collections.unmodifiableList(m_candidates);
    }

    /**
     * The candidates not given up, in the order of the traversal; the first is the context.
     *
     * @return the candidates; empty before the traversal and when there is none
     */
    public List<PSSComponentInst> order() {
        return m_left == null ? Collections.<PSSComponentInst>emptyList() : Collections.unmodifiableList(m_left);
    }

    /** True when the traversal has a choice of context: two or more candidates. */
    private boolean hasChoice() {
        return m_candidates != null && m_candidates.size() > 1;
    }

    @Override
    public PSSInst getReference() {
        m_read = true;
        return context();
    }

    @Override
    public PSSRefVal toVal() {
        m_read = true;
        if (m_ref != null)
            return m_ref;
        PSSInst inst = context();
        return inst == null ? null : new PSSRefVal(getTypeModel(), inst);
    }

    /**
     * Notes, when the solve of the traversal begins, whether the field initializers or
     * pre_solve read comp since the context was chosen. They run once, with the first
     * candidate of the order, also when it is given up later, so the error that ends a
     * traversal whose candidates are all given up says so.
     */
    public void beginSolve() {
        m_read_before_solve = m_read;
    }

    /** The note of the errors that end a traversal with a choice: what ran with the first candidate. */
    private String ranOnceText() {
        return m_read_before_solve && m_first != null ? "; pre_solve and the field initializers ran once, with "
                + m_first.componentPath() + ", and read comp" : "";
    }

    /**
     * Section 13.4.5, for the constraints that read comp and no field the solve of
     * the action draws, as 'comp.tag > 1', 'comp in [...]' or an in-line constraint
     * whose other operands are fixed: such a constraint decides on comp alone, so it is
     * decided once per candidate here, before any field is drawn, and taken out of the
     * solve, where it could only fail every draw. The candidates for which one is false
     * are given up; when none is left, the run ends in an OVERCONSTRAINT error that
     * names the candidates. The comp domain logged is the set of the candidates left.
     * Called for each solver of the traversal; a later call takes the same constraints
     * out again.
     *
     * @param solver the solver of the action, its rand lists expanded
     */
    public void keepFeasible(PSSSolver solver) {
        if (!hasChoice())
            return;
        boolean first = m_filters == null;
        if (first)
            m_filters = new ArrayList<Filter>();
        for (Map.Entry<PSSInst, PSSConstraintList> e : solver.getInstList().entrySet()) {
            PSSConstraintList list = e.getValue();
            for (int i = 0; i < list.size(); i++) {
                PSSConstraint c = list.get(i);
                boolean filter = first ? decidesAlone(c, e.getKey()) : isFilter(c, e.getKey());
                if (!filter)
                    continue;
                if (first)
                    m_filters.add(new Filter(c, e.getKey()));
                list.remove(i--);
            }
        }
        if (!first || m_filters.isEmpty())
            return;
        exclude(this::satisfiesFilters);
        PSSRefDomain left = new PSSRefDomain();
        for (PSSComponentInst c : m_candidates) {
            if (m_left.contains(c))
                left.add(new PSSRefVal(getTypeModel(), c));
        }
        run().log().Info(getId() + " domain: " + left.getText());
    }

    /**
     * True when c reads comp and no field that the solve of the action draws. A
     * constraint that is wrongly taken for one is lost to the solve, while one wrongly
     * left in only costs retries, so every doubt answers false: c must be an expression
     * constraint whose nodes are all of the kinds of PSSPathReads.closed(), and the
     * instances it reads, the operands of getInsts() and every instance seen in an
     * evaluation with each candidate (PSSPathReads.evalObserved), must all be fixed.
     * The evaluation runs with every candidate, so an operand that it does not reach
     * with one candidate is seen with those that reach it, and when none reaches it the
     * value follows from comp alone for every candidate. A constraint
     * that cannot be evaluated here is left to the solve, which reports what it raises.
     */
    private boolean decidesAlone(PSSConstraint c, PSSInst item) {
        if (!(c instanceof PSSExpressionConstraint))
            return false;
        PSSExpression x = ((PSSExpressionConstraint) c).getExpression();
        if (!PSSPathReads.closed(x))
            return false;
        PSSActionInst action = action();
        boolean[] drawn = { false };
        boolean read = false;
        try {
            for (PSSInst v : x.getInsts(item)) {
                if (v == null || !fixedIn(v, action))
                    return false;
            }
            for (PSSComponentInst cand : m_left) {
                setReference(cand);
                m_read = false;
                PSSPathReads.evalObserved(x, item, v -> drawn[0] |= !fixedIn(v, action));
                read |= m_read;
                if (drawn[0])
                    return false;
            }
            return read;
        } catch (RuntimeException e) {
            return false;
        } finally {
            setReference(m_left.get(0));
        }
    }

    /**
     * True when the solve of action does not draw v and nothing in it. A component, an
     * action or comp is a scope that a path passes through; the fields read in it are
     * seen on their own. Any other instance is fixed when it is no random field and
     * holds no random field, or when it belongs to another action whose traversal has
     * begun, which has solved it. A random field of action, of a flow object it
     * references, of an action not yet traversed or of no action at all may be drawn.
     */
    private static boolean fixedIn(PSSInst v, PSSActionInst action) {
        if (v instanceof PSSComponentRefInst || v instanceof PSSComponentInst || v instanceof PSSActionInst)
            return true;
        if (!v.isRandomable())
            return partsFixedIn(v, action);
        List<PSSInst> objects = new ArrayList<PSSInst>();
        for (PSSInst child : action.getInsts()) {
            if (child instanceof PSSFlowRefInst && ((PSSFlowRefInst) child).getVar() != null)
                objects.add(((PSSFlowRefInst) child).getVar());
        }
        for (PSSInst p = v.getContainer(); p != null; p = p.getContainer()) {
            if (p == action || objects.contains(p))
                return false;
            if (p instanceof PSSActionInst)
                return p.isTraversed();
        }
        return false;
    }

    /** True when every element or field of v, an array, a list or a struct, is fixed. */
    private static boolean partsFixedIn(PSSInst v, PSSActionInst action) {
        List<PSSInst> parts;
        if (v instanceof PSSArrayInst)
            parts = ((PSSArrayInst) v).elements();
        else if (v instanceof PSSListInst)
            parts = ((PSSListInst) v).elements();
        else if (v instanceof PSSStructInst)
            parts = v.getInsts();
        else
            return true;
        for (PSSInst p : parts) {
            if (!fixedIn(p, action))
                return false;
        }
        return true;
    }

    private boolean isFilter(PSSConstraint c, PSSInst item) {
        for (Filter f : m_filters) {
            if (f.constraint == c && f.item == item)
                return true;
        }
        return false;
    }

    /**
     * Stops with the [UNSUPPORTED] error of PSSHandleComp.heldRandomError when the filters
     * leave none of tried and one of tried fails only filters that read a random field of
     * the holder of the handle (PSSHandleComp.heldRandom): the holder drew that field
     * before the traversal, where Section 13.4.9 would have it drawn for a candidate to
     * satisfy them. A candidate that fails another filter leaves the OVERCONSTRAINT
     * error of overconstrained().
     *
     * @param tried the candidates the filters were tested on
     */
    private void rejectHeldRandom(List<PSSComponentInst> tried) {
        for (PSSComponentInst cand : tried) {
            setReference(cand);
            Filter held = null;
            PSSInst field = null;
            boolean other_fails = false;
            for (Filter f : m_filters) {
                if (((PSSExpressionConstraint) f.constraint).getExpression().eval(f.item).toBool())
                    continue;
                PSSInst v = PSSHandleComp.heldRandom(f.constraint, f.item, action());
                if (v == null)
                    other_fails = true;
                else if (held == null) {
                    held = f;
                    field = v;
                }
            }
            if (held != null && !other_fails)
                throw PSSHandleComp.heldRandomError(held.constraint, field, action());
        }
    }

    /** True when every constraint that decides on comp alone holds with c as the context. */
    private boolean satisfiesFilters(PSSComponentInst c) {
        setReference(c);
        for (Filter f : m_filters) {
            PSSExpression x = ((PSSExpressionConstraint) f.constraint).getExpression();
            if (!x.eval(f.item).toBool())
                return false;
        }
        return true;
    }

    /**
     * Gives up the candidates that fail passes; the first one left becomes the context.
     * When none is left, the run ends in the OVERCONSTRAINT error of overconstrained(),
     * or in the [UNSUPPORTED] error of rejectHeldRandom().
     *
     * @param passes the test of a candidate
     */
    void exclude(Predicate<PSSComponentInst> passes) {
        PSSInst context = m_left.get(0);
        List<PSSComponentInst> tried = m_left;
        List<PSSComponentInst> left = new ArrayList<PSSComponentInst>();
        for (PSSComponentInst c : m_left) {
            if (passes.test(c))
                left.add(c);
            else
                m_excluded.add(c);
        }
        m_left = left;
        if (m_left.isEmpty() && m_filters != null)
            rejectHeldRandom(tried);
        if (m_left.isEmpty())
            overconstrained();
        setReference(m_left.get(0));
        if (m_left.get(0) != context)
            logContext(context.componentPath() + " fails a constraint on comp");
    }

    /**
     * Section 13.4.5: the solve with the context has failed, so the context is given up
     * and the next candidate of the order becomes the context; the caller solves again
     * from the state before the solve. With one candidate or none there is nothing to
     * give up. When every candidate is given up, the run ends with the first failure of
     * a candidate tried that is UNSUPPORTED (see PSSSolver.noValues), as that candidate
     * might have held with the construct supported, and otherwise in
     * one error that names comp, the candidates and that failure: an OVERCONSTRAINT
     * error when it was an empty domain, else a randomize fail.
     *
     * @param reason the failure of the solve
     * @return true when there is a next candidate; false when there is no choice
     */
    public boolean abandon(PSSException reason) {
        if (!hasChoice())
            return false;
        PSSComponentInst failed = m_left.remove(0);
        m_domain = null;
        if (m_unsupported == null && "UNSUPPORTED".equals(reason.getID()))
            m_unsupported = reason;
        if (m_left.isEmpty()) {
            if (m_unsupported != null)
                throw m_unsupported;
            String text = candidatesText() + "; ";
            if (!m_excluded.isEmpty()) {
                List<PSSComponentInst> excluded = new ArrayList<PSSComponentInst>(m_candidates);
                excluded.retainAll(m_excluded);
                text += "the constraints on comp exclude " + paths(excluded) + ", and ";
            }
            text += "the solve fails with each " + (m_excluded.isEmpty() ? "" : "other ") + "candidate, last with "
                    + failed.componentPath() + ": " + reason.getMessage() + ranOnceText();
            if ("OVERCONSTRAINT".equals(reason.getID()))
                PSSMessage.Error("OVERCONSTRAINT", "'" + componentPath() + "' is over-constrained; " + text);
            PSSMessage.Error(PSSSolver.RANDOMIZE, "randomize fail: no values found with any candidate of '" + componentPath()
                    + "'; " + text);
        }
        setReference(m_left.get(0));
        logContext("the solve with " + failed.componentPath() + " fails: " + reason.getMessage());
        return true;
    }

    private void logContext(String why) {
        run().log().Info("comp of '" + contextType(action()).getId() + "::" + getParent().getType() + "': "
                + m_ref.getInst().componentPath() + " (" + why + ")");
    }

    /**
     * Keeps the context: a solve draws nothing for comp. A domain that the constraints
     * of the solve give and that excludes the context ends the solve as an empty domain.
     */
    @Override
    public void randomize() {
        if (m_candidates == null)
            chooseContext();
        if (m_candidates.isEmpty() || m_domain == null || m_domain.contains(m_ref.getInst()))
            return;
        if (!hasChoice())
            overconstrained();
        PSSMessage.Error("OVERCONSTRAINT", "'" + componentPath() + "' is over-constrained; the constraints give it "
                + m_domain.getText() + ", which excludes the context " + m_ref.getInst().componentPath());
    }

    /** The domain of the candidates, or of the fallback alone; nothing is kept or drawn. */
    @Override
    public PSSRefDomain getInitDomain() {
        List<PSSComponentInst> candidates = m_candidates;
        PSSInst fallback = m_fallback;
        if (candidates == null) {
            Search s = search();
            candidates = s.candidates;
            fallback = s.fallback;
        }
        PSSRefDomain res = new PSSRefDomain();
        for (PSSComponentInst c : candidates)
            res.add(new PSSRefVal(getTypeModel(), c));
        if (candidates.isEmpty() && fallback != null)
            res.add(new PSSRefVal(getTypeModel(), fallback));
        return res;
    }

    @Override
    public void assignDomain(PSSDomain domain) {
        if (domain instanceof PSSRefDomain) {
            if (domain.isEmpty())
                overconstrained();
            m_domain = (PSSRefDomain) domain;
        }
    }

    /**
     * Stops on a domain that leaves no instance; the ID is the one of an empty domain of
     * any field, which the solver handles as such.
     */
    private void overconstrained() {
        Search s = search();
        List<PSSComponentInst> candidates = m_candidates != null ? m_candidates : s.candidates;
        PSSInst start = m_candidates != null ? m_start : s.start;
        PSSInst fallback = m_candidates != null ? m_fallback : s.fallback;
        String c = s.type == null ? "?" : s.type.getId();
        String text = "'" + componentPath() + "' is over-constrained; ";
        if (candidates.isEmpty()) {
            text += "the subtree of '" + pathOf(start) + "' has no instance of '" + c
                    + "' (PSS 3.1 Section 9.1.5.1), and comp is '" + pathOf(fallback) + "'";
        } else {
            text += candidatesText(c, start, candidates);
            if (m_candidates != null && hasChoice())
                text += ranOnceText();
        }
        PSSMessage.Error("OVERCONSTRAINT", text);
    }

    private String candidatesText() {
        return candidatesText(contextType(action()).getId(), m_start, m_candidates);
    }

    private static String candidatesText(String type, PSSInst start, List<PSSComponentInst> candidates) {
        return "the candidates are the instances of '" + type + "' in the subtree of '" + pathOf(start)
                + "' (PSS 3.1 Section 11.3.1.1 f)): " + paths(candidates);
    }

    private static String paths(List<PSSComponentInst> insts) {
        List<String> paths = new ArrayList<String>();
        for (PSSComponentInst i : insts)
            paths.add(i.componentPath());
        return String.join(", ", paths);
    }

    private static String pathOf(PSSInst inst) {
        return inst == null ? "null" : inst.componentPath();
    }

    @Override
    public PSSDomain getDomain() {
        return m_domain;
    }

    @Override
    public void restoreDomain(PSSDomain domain) {
        m_domain = (PSSRefDomain) domain;
    }

}
