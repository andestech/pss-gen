package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSModel;
import pssgen.solver.PSSExpressionConstraint;
import pssgen.solver.PSSFlowConstraints;
import pssgen.solver.PSSFlowDefaults;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;

public class PSSTraversalList {
	/**
	 * PSSGen's limit of the actions inferred in one chain. PSS 3.1 Sections 14.1 and
	 * 5.3.2 leave the inferencing limit to the tool and require an error when it is
	 * exceeded; Annex E c): at the maximum depth the tool "shall infer a terminating
	 * action if one is available", which PSSGen takes as one without an input of its own.
	 */
	static final int INFER_DEPTH_LIMIT = 32;
	/**
	 * PSSGen's limit of the actions inferred for one input of a traversal of an activity,
	 * its chains together.
	 */
	static final int INFER_TREE_LIMIT = 1024;

	ArrayList <PSSTraversal> m_list;
	/** the action instance whose sub-actions these are */
	private final PSSActionInst m_owner;
	/** The number of sub-actions at the head of m_list that are traversed. */
	private int m_traversed;
	/** the handles that a traversed sub-action is a traversal of */
	private final Set<PSSActionInst> m_handles = new LinkedHashSet<PSSActionInst>();
	/** whether a traversal of the sub-actions is in progress */
	private boolean m_traversing;
	/**
	 * whether the activity of m_owner is evaluated: no bind statement can still name a
	 * reference of the sub-actions, so an input that none names is decided when its
	 * action is reached
	 */
	private boolean m_evaluated;
	/**
	 * per input of a traversal of the activity, the actions inferred for it so far, those
	 * that the activities of inferred actions need included
	 */
	private final IdentityHashMap<PSSFlowRefInst, Integer> m_inferred = new IdentityHashMap<PSSFlowRefInst, Integer>();

	/** An input that reads a reused output, as reuse decided it. */
	private static final class Reused {
		/** the output it reads */
		PSSFlowRefInst output;
		/** the inputs that read it together: the input, and those bound to its object before */
		List<PSSFlowRefInst> inputs;
		/** the object those inputs were bound to before, or null */
		PSSInst before;
		/** the outputs examined for it, the one it reads included, which it is not to read again */
		final Set<PSSFlowRefInst> examined = Collections.newSetFromMap(new IdentityHashMap<PSSFlowRefInst, Boolean>());
	}

	/** per input of a sub-action not solved yet that reads a reused output, the decision */
	private final IdentityHashMap<PSSFlowRefInst, Reused> m_reused = new IdentityHashMap<PSSFlowRefInst, Reused>();

	/** A schedule statement of the activity (PSS 3.1 Section 11.3.5) that has recorded traversals. */
	private static final class Schedule {
		/** the file, line and column of the statement, as a message starts with them */
		final String where;
		/** the schedule statement that has this one in a sub-activity, or null */
		final Schedule outer;
		/** the sub-activity of outer that has this statement */
		final int outer_part;
		/** the sub-activity that is evaluated, counted in the order they are evaluated */
		int part;
		/** whether its traversals have the order they are traversed in */
		boolean ordered;

		Schedule(String where, Schedule outer) {
			this.where = where;
			this.outer = outer;
			this.outer_part = outer == null ? 0 : outer.part;
		}
	}

	/** Where a schedule statement recorded a traversal. */
	private static final class Scheduled {
		/** the schedule statements around the traversal, the outermost first */
		final Schedule[] schedules;
		/** per schedule statement, its sub-activity that recorded the traversal */
		final int[] parts;
		/** the place of the traversal among those that schedule statements recorded */
		final int place;

		Scheduled(Schedule innermost, int place) {
			int depth = 0;
			for (Schedule s = innermost; s != null; s = s.outer)
				depth++;
			schedules = new Schedule[depth];
			parts = new int[depth];
			int part = innermost.part;
			for (Schedule s = innermost; s != null; s = s.outer) {
				schedules[--depth] = s;
				parts[depth] = part;
				part = s.outer_part;
			}
			this.place = place;
		}

		/**
		 * Whether a schedule statement leaves this traversal and other, of one outermost
		 * schedule statement, in any order: they are in two of its sub-activities. Two
		 * traversals of one sub-activity keep the order they were recorded in, unless a
		 * schedule statement in it does the same for them.
		 */
		boolean inAnyOrderWith(Scheduled other) {
			for (int i = 0; i < schedules.length && i < other.schedules.length; i++) {
				if (schedules[i] != other.schedules[i])
					return false;
				if (parts[i] != other.parts[i])
					return true;
			}
			return false;
		}
	}

	/** the innermost schedule statement that is being evaluated, or null */
	private Schedule m_schedule;
	/** per traversal that a schedule statement recorded, where it did */
	private final IdentityHashMap<PSSTraversal, Scheduled> m_scheduled = new IdentityHashMap<PSSTraversal, Scheduled>();

	public PSSTraversalList(PSSActionInst owner) {
		m_list = new ArrayList <PSSTraversal>();
		m_owner = owner;
	}

	/**
	 * Records the traversal of inst. The equalities between its own references, of its
	 * type and of the with block, which is attached before, make them refer to one
	 * object now, before anything decides its inputs (see PSSFlowEquality).
	 */
	public void addSequence(PSSActionInst inst) {
		inst.setScheduled();
		inst.setHolder(this);
		PSSTraversal t = new PSSTraversal(inst);
		m_list.add(t);
		noteDefaults(inst);
		if (m_schedule != null)
			m_scheduled.put(t, new Scheduled(m_schedule, m_scheduled.size()));
		PSSFlowEquality.applyOwn(m_owner, inst);
	}

	/**
	 * A schedule statement at where starts to evaluate its sub-activities, in the order
	 * it has drawn. PSS 3.1 Section 11.3.5.1 b) permits any order of their actions that
	 * "keeps all scheduling dependencies within the sets and introduces (at least) the
	 * necessary scheduling dependencies across the sets in order to comply with the rules
	 * of input-output binding of actions", so the traversals recorded up to endSchedule()
	 * are traversed in the order of orderScheduled().
	 */
	public void beginSchedule(String where) {
		m_schedule = new Schedule(where, m_schedule);
	}

	/** The schedule statement that is evaluated goes on to its next sub-activity. */
	public void nextScheduled() {
		m_schedule.part++;
	}

	/** The schedule statement that is evaluated has evaluated its sub-activities. */
	public void endSchedule() {
		m_schedule = m_schedule.outer;
	}

	/**
	 * Gives the traversals of the outermost schedule statement that recorded the next
	 * traversal, those not started yet, an order that its rules permit (see
	 * beginSchedule): the order they were recorded in when that has every action after
	 * the actions whose outputs it inputs (PSS 3.1 Section 9.3.1.1 e): "Execution of a
	 * consuming action that inputs a buffer shall not begin until after the execution of
	 * the producing action completes"), else the first order after it in which each
	 * traversal comes as early as those actions, and the traversals in front of it in
	 * its sub-activity, allow. While the activity is evaluated, a later bind statement may
	 * give an action another output to wait for, so the order is decided again then.
	 */
	private void orderScheduled() {
		if (m_traversed >= m_list.size())
			return;
		Scheduled next = m_scheduled.get(m_list.get(m_traversed));
		if (next == null || next.schedules[0].ordered)
			return;
		Schedule outermost = next.schedules[0];
		outermost.ordered = m_evaluated;

		List<Integer> slots = new ArrayList<Integer>();
		List<PSSTraversal> rest = new ArrayList<PSSTraversal>();
		IdentityHashMap<PSSInst, PSSTraversal> of = new IdentityHashMap<PSSInst, PSSTraversal>();
		for (int i = m_traversed; i < m_list.size(); i++) {
			PSSTraversal t = m_list.get(i);
			Scheduled s = m_scheduled.get(t);
			if (s != null && s.schedules[0] == outermost && !t.m_started) {
				slots.add(i);
				rest.add(t);
				of.put(t.getInst(), t);
			}
		}
		IdentityHashMap<PSSTraversal, Set<PSSTraversal>> producers = new IdentityHashMap<PSSTraversal, Set<PSSTraversal>>();
		Set<PSSTraversal> front = Collections.newSetFromMap(new IdentityHashMap<PSSTraversal, Boolean>());
		boolean in_order = true;
		for (PSSTraversal t : rest) {
			Set<PSSTraversal> p = producersOf(t, of);
			producers.put(t, p);
			in_order &= front.containsAll(p);
			front.add(t);
		}
		if (in_order)
			return;

		List<PSSTraversal> order = new ArrayList<PSSTraversal>();
		while (!rest.isEmpty()) {
			PSSTraversal ready = null;
			for (int i = 0; ready == null && i < rest.size(); i++) {
				if (waitsForNone(rest.get(i), rest, producers.get(rest.get(i))))
					ready = rest.get(i);
			}
			if (ready == null) {
				StringBuilder names = new StringBuilder();
				for (PSSTraversal t : rest)
					names.append(names.length() == 0 ? "'" : ", '").append(t.getInst().getHierarchyId()).append("'");
				PSSMessage.Error("PSS 3.1 Section 11.3.5", outermost.where + "no order of the schedule lets " + names
					+ " each start after the actions in front of it in its sub-activity and after the action"
					+ " whose output it inputs");
			}
			rest.remove(ready);
			order.add(ready);
		}
		for (int i = 0; i < order.size(); i++)
			m_list.set(slots.get(i), order.get(i));
		m_inert_upto = 0;
	}

	/**
	 * Whether none of rest has to be traversed before t: none is in producers, and none
	 * was recorded in front of t in a sub-activity that keeps its order.
	 */
	private boolean waitsForNone(PSSTraversal t, List<PSSTraversal> rest, Set<PSSTraversal> producers) {
		Scheduled s = m_scheduled.get(t);
		for (PSSTraversal other : rest) {
			if (other == t)
				continue;
			Scheduled o = m_scheduled.get(other);
			if (producers.contains(other) || o.place < s.place && !o.inAnyOrderWith(s))
				return false;
		}
		return true;
	}

	/**
	 * The traversals among of, other than t, whose actions output a flow object that an
	 * input of the action of t is bound to; an output of an action inside such an action
	 * counts as its own.
	 */
	private static Set<PSSTraversal> producersOf(PSSTraversal t, IdentityHashMap<PSSInst, PSSTraversal> of) {
		Set<PSSTraversal> res = Collections.newSetFromMap(new IdentityHashMap<PSSTraversal, Boolean>());
		for (PSSInst child : t.getInst().getInsts()) {
			if (!(child instanceof PSSFlowRefInst) || ((PSSFlowRefInst) child).isOutput()
					|| !(((PSSFlowRefInst) child).getVar() instanceof PSSStructInst))
				continue;
			for (PSSFlowRefInst o : ((PSSStructInst) ((PSSFlowRefInst) child).getVar()).getReferences()) {
				if (!o.isOutput())
					continue;
				for (PSSInst a = o.getParent(); a != null; a = a.getParent()) {
					PSSTraversal producer = of.get(a);
					if (producer != null) {
						if (producer != t)
							res.add(producer);
						break;
					}
				}
			}
		}
		return res;
	}

	int size() {
		return m_list.size();
	}

	/** Records that the activity of the owner is evaluated (see m_evaluated). */
	public void setEvaluated() {
		m_evaluated = true;
	}

	/** @return true once the activity of the owner is evaluated */
	public boolean isEvaluated() {
		return m_evaluated;
	}

	/**
	 * Traverses the sub-actions in the order the activity recorded them. An input that no
	 * bind statement names is decided when its action is reached: it reads an output
	 * that an action completed before (PSS 3.1 Section 14.1 b)), or an action inferred
	 * for it is traversed right before it.
	 */
	public void traverse() {
		traverseUpTo(null, false);
	}

	/**
	 * Gives the outputs that no bind statement names a flow object each, which no action
	 * inputs (PSS 3.1 Section 9.3.1.1 d): a buffer object may be the input of zero
	 * actions). Stream and state references stop the run first (see
	 * rejectUnsupportedRefs).
	 */
	public void inferSubAction() {
		for (int i=0; i<m_list.size(); i++) {
			PSSActionInst sub_ah = m_list.get(i).getInst();
			sub_ah.rejectUnsupportedRefs();
			newOutputObjects(sub_ah);
		}
	}

	/** Binds every output of inst that is not bound to a new flow object of its type. */
	private void newOutputObjects(PSSActionInst inst) {
		PSSUnboundRefList list = inst.getUnboundRefList();
		for (int j = 0; j < list.size(); j++) {
			PSSUnboundRef uref = list.get(j);
			if (uref.isOutput()) {
				PSSInst flowobj = uref.getTypeModel().declInst("", true);
				m_owner.addInst(flowobj);
				uref.bind(flowobj);
			}
		}
	}

	/**
	 * Decides the inputs of the sub-action at index that are not bound to an output (see
	 * isUndecided), in the order they are declared: each reads an available output (see
	 * reuse), or an action is inferred to output its object and inserted at index, to be
	 * traversed first.
	 *
	 * @return true when an action is inserted at index; its own inputs are decided next
	 */
	private boolean resolveInputs(int index) {
		PSSTraversal t = m_list.get(index);
		PSSActionInst sub = t.getInst();
		if (!hasUnboundRef(index))
			return false;
		sub.rejectUnsupportedRefs();
		newOutputObjects(sub);
		for (PSSInst child : sub.getInsts()) {
			if (!(child instanceof PSSFlowRefInst))
				continue;
			PSSFlowRefInst r = (PSSFlowRefInst) child;
			if (!isUndecided(r) || reuse(r))
				continue;
			infer(t, r, index);
			return true;
		}
		return false;
	}

	/**
	 * PSS 3.1 Section 14.1 a): an input "not explicitly bound to an output" needs an
	 * output to read: one that no statement binds, or one whose object has no output that
	 * decides its inputs (see PSSFlowJoin.decidesInputs). Bind statements or equality
	 * constraints bind it only to inputs, or equality constraints only to outputs of
	 * actions that take no part in the scenario, whose object no action of the scenario
	 * outputs (9.3.1.1 d): a buffer object is the output of exactly one action). While the
	 * activity is evaluated, an action whose traversal statement is not reached yet takes
	 * no part, so the consumers on an object that only equality constraints bind to its
	 * output wait for the activity to be evaluated.
	 */
	private static boolean isUndecided(PSSFlowRefInst r) {
		return !r.isOutput() && (!r.isBound()
			|| r.getVar() instanceof PSSStructInst && !PSSFlowJoin.hasDecidingOutput(r.getVar()));
	}

	/**
	 * r and the other inputs on its object that take part in the scenario, in the order
	 * of the object's references: those that read an output with r, or are decided with
	 * it.
	 */
	private static List<PSSFlowRefInst> inputsWith(PSSFlowRefInst r) {
		List<PSSFlowRefInst> inputs = new ArrayList<PSSFlowRefInst>();
		if (r.getVar() instanceof PSSStructInst) {
			for (PSSFlowRefInst q : ((PSSStructInst) r.getVar()).getReferences()) {
				if (q == r || !q.isOutput() && PSSFlowJoin.takesPart(q))
					inputs.add(q);
			}
		}
		if (!inputs.contains(r))
			inputs.add(0, r);
		return inputs;
	}

	/**
	 * PSS 3.1 Section 14.1 b): an input reads the output of an action traversed or
	 * inferred before it, when one is available. The outputs of the completed actions of
	 * the run whose objects no action still to be solved refers to, other than through
	 * a reference that reads them unchanged (see PSSFlowObjects.isEligible), are tried
	 * most recent first, each once for r; the
	 * first whose values satisfy the input is taken. The input then reads them unchanged:
	 * its action is solved after them and cannot change them for the actions that read
	 * them before. So an output is not taken when its values do not satisfy, as
	 * equalities, the defaults in effect through r (13.1.11 a)), when those defaults
	 * contradict those through the other references to the object (13.1.11 h)), or when
	 * a constraint of r's action that reads the object and values that are already
	 * decided does not hold on them or its evaluation reports an error on them (13.4.3,
	 * see PSSFlowConstraints.decidedOn), or, once r's action is traversed and its fields
	 * exist, when those that also read rand fields of r's action provably leave one of
	 * them no value (see PSSFlowConstraints.noSolution). The other constraints of r's
	 * action hold or fail in its solve; when that solve finds no solution or stops with
	 * an error, r is decided again (see retryInput).
	 *
	 * An input that bind statements or equality constraints bound to other inputs before
	 * reads the output together with them, each checked as r is, when they are all inputs
	 * of r's action; an input of an action that takes no part in the scenario stays on
	 * the object it was bound to. When an input of another action, or of another
	 * traversal of the handle of r's action, is among them, no output is reused: that
	 * action is solved after r's on the values, and when its solve then finds none
	 * with them, the reuse cannot be taken back from r's action, whose solve is complete;
	 * an action is inferred instead, whose output each of them solves again.
	 *
	 * @param r an input that is not bound to an output
	 * @return true when r is bound to an available output
	 */
	private boolean reuse(PSSFlowRefInst r) {
		PSSInst before = r.getVar();
		List<PSSFlowRefInst> inputs = inputsWith(r);
		for (PSSFlowRefInst q : inputs) {
			if (q.getParent() == r.getParent())
				continue;
			PSSActionInst consumer = (PSSActionInst) r.getParent();
			String other = consumer.isTraversalOfSameHandle((PSSActionInst) q.getParent())
				? "the input '" + q.getId() + "' of another traversal of '" + consumer.getHierarchyId() + "'"
				: "the input of '" + q.getHierarchyId() + "'";
			m_owner.run().log().Info("Reuse: no output is tried for '" + r.getHierarchyId() + "': its flow object"
				+ " is also " + other);
			return false;
		}
		PSSFlowObjects flow = PSSFlowObjects.of(m_owner.run());
		Reused decision = m_reused.remove(r);
		if (decision == null)
			decision = new Reused();
		for (PSSFlowRefInst q : inputs)
			m_reused.remove(q);
		decision.inputs = inputs;
		decision.before = before;
		for (PSSFlowRefInst o : flow.available(r.getTypeModel())) {
			if (decision.examined.contains(o) || !flow.isEligible(o))
				continue;
			decision.examined.add(o);
			PSSStructInst object = (PSSStructInst) o.getVar();
			for (PSSFlowRefInst q : inputs)
				q.bind(object);
			String why = null;
			for (int i = 0; why == null && i < inputs.size(); i++)
				why = rejection(inputs.get(i), object);
			if (why == null) {
				decision.output = o;
				for (PSSFlowRefInst q : inputs) {
					q.setFixed(true);
					m_reused.put(q, decision);
					m_owner.run().log().Info("Reuse output: " + ((PSSActionInst) o.getParent()).getTypeDecl().getId() + "."
						+ o.getId() + " for " + ((PSSActionInst) q.getParent()).getTypeDecl().getId() + "." + q.getId());
				}
				return true;
			}
			for (PSSFlowRefInst q : inputs)
				q.bind(before);
			logRejection(o, r, why);
		}
		return false;
	}

	/**
	 * Which traversal of its handle action is, as "traversal 2 of 3", when the handle is
	 * traversed more than once; the same for each action above it whose handle is, with
	 * the path of that handle, as the actions under the traversals of one handle have
	 * the same paths too.
	 *
	 * @return the text, or null when no handle on the path of action is traversed more
	 *         than once
	 */
	private static String traversalNumbers(PSSActionInst action) {
		List<String> parts = new ArrayList<String>();
		for (PSSInst i = action; i != null; i = i.getParent()) {
			if (!(i instanceof PSSActionInst))
				continue;
			List<PSSActionInst> traversals = ((PSSActionInst) i).getTraversals();
			if (traversals.size() > 1)
				parts.add("traversal " + (traversals.indexOf(i) + 1) + " of " + traversals.size()
					+ (i == action ? "" : " of '" + i.getHierarchyId() + "'"));
		}
		return parts.isEmpty() ? null : String.join(", ", parts);
	}

	private void logRejection(PSSFlowRefInst o, PSSFlowRefInst r, String why) {
		if (PSSFlowObjects.of(m_owner.run()).firstRejection(o, r))
			m_owner.run().log().Info("Reuse: output " + outputName(o) + " not reused for '" + r.getHierarchyId()
				+ "': " + why);
	}

	/**
	 * The name of output o in a message. An inferred action has no place in the instance
	 * tree, so its output is also named by the input it was inferred for, the first
	 * input bound to its object (see infer). The traversals of one action handle have
	 * outputs of one path, so the output of a handle traversed more than once is also
	 * named by its traversal (see traversalNumbers).
	 */
	private static String outputName(PSSFlowRefInst o) {
		String name = "'" + o.getHierarchyId() + "'";
		PSSActionInst action = (PSSActionInst) o.getParent();
		String traversal = traversalNumbers(action);
		if (traversal != null)
			return name + " (" + traversal + ")";
		if (action.getInferringAction() == null)
			return name;
		for (PSSFlowRefInst q : ((PSSStructInst) o.getVar()).getReferences()) {
			if (!q.isOutput())
				return name + " of the action inferred for '" + q.getHierarchyId() + "'";
		}
		return name;
	}

	/**
	 * PSS 3.1 Section 14.1: an implementation "shall execute a scenario that reflects a
	 * valid completion" of the model, so an input that no bind statement names reads an
	 * available output only when the solve of its action finds a solution with it, and
	 * otherwise an action is inferred for it, as when no output is available. Called
	 * when the solve of consumer finds no solution or stops with an error, such as a
	 * division by zero (8.5.1), whether or not the values of a reused output give that
	 * error, as the solve does not tell which values do: the last input of
	 * consumer, in the order they are declared, that reads a reused output is decided
	 * again, as reuse decides it, without the outputs examined for it before; when no
	 * output is left, an action is inferred for it, inserted in front of consumer and
	 * traversed, its own inputs decided first. The solve of consumer then starts again.
	 * The draws of the solve taken back are undone first, so that a reuse that is not
	 * kept leaves the random values of the run as they are without it.
	 *
	 * @param consumer an action whose solve found no solution or stopped with an error
	 * @param failure  the failure of that solve
	 * @param drawn    the state of the random source when that solve started
	 * @return false when no input of consumer reads a reused output
	 */
	public static boolean retryInput(PSSActionInst consumer, PSSException failure, long drawn) {
		PSSTraversalList holder = consumer.getHolder();
		return holder != null && holder.retry(consumer, failure, drawn);
	}

	private boolean retry(PSSActionInst consumer, PSSException failure, long drawn) {
		PSSFlowRefInst r = null;
		for (PSSInst child : consumer.getInsts()) {
			if (child instanceof PSSFlowRefInst && ((PSSFlowRefInst) child).isFixed())
				r = (PSSFlowRefInst) child;
		}
		Reused decision = r == null ? null : m_reused.get(r);
		if (decision == null)
			return false;
		consumer.run().random().restore(drawn);
		for (PSSFlowRefInst q : decision.inputs) {
			q.setFixed(false);
			q.bind(decision.before);
		}
		logRejection(decision.output, r, "the solve of '" + consumer.getHierarchyId() + "' "
			+ (PSSSolver.givesUp(failure) ? "finds no solution with its values (" + failure.getMessage() + ")"
				: "stops with an error while it reads this output (" + PSSFlowConstraints.errorText(failure) + ")"));
		if (!reuse(r)) {
			int at = indexOf(consumer);
			infer(m_list.get(at), r, at);
			m_traversed++;
			traverseInferred(consumer, at);
		}
		PSSFlowDefaults.checkReferences(consumer);
		return true;
	}

	/** Forgets the reuse decisions of the inputs of action, whose solve is complete. */
	public static void solved(PSSActionInst action) {
		PSSTraversalList holder = action.getHolder();
		if (holder == null || holder.m_reused.isEmpty())
			return;
		for (PSSInst child : action.getInsts()) {
			if (child instanceof PSSFlowRefInst)
				holder.m_reused.remove(child);
		}
	}

	/**
	 * Traverses the actions inferred in front of consumer, from at, while consumer, whose
	 * traversal has started, is solved: each one's inputs are decided first, as in
	 * traverseUpTo.
	 */
	private void traverseInferred(PSSActionInst consumer, int at) {
		int pos = at;
		while (m_list.get(pos).getInst() != consumer) {
			if (resolveInputs(pos)) {
				m_traversed++;
				continue;
			}
			PSSTraversal t = m_list.get(pos);
			start(t);
			pos = indexOf(t.getInst()) + 1;
		}
	}

	/** The traversal of inst in m_list, or null. */
	private PSSTraversal traversalOf(PSSActionInst inst) {
		for (PSSTraversal t : m_list) {
			if (t.getInst() == inst)
				return t;
		}
		return null;
	}

	/** The index of the traversal of inst in m_list. */
	private int indexOf(PSSActionInst inst) {
		for (int i = 0; i < m_list.size(); i++) {
			if (m_list.get(i).getInst() == inst)
				return i;
		}
		throw new IllegalStateException("no traversal of " + inst.getHierarchyId());
	}

	/** Traverses the action of t, whose inputs are decided. */
	private void start(PSSTraversal t) {
		t.m_started = true;
		PSSActionInst sub = t.getInst();
		rejectConsumedOutputs(sub);
		if (sub.getTraversedHandle() != null)
			m_handles.add(sub.getTraversedHandle());
		sub.takeHandlePlaceToTraverse();
		try {
			((PSSActionModel) sub.getTypeDecl()).traverse(sub);
		} catch (StackOverflowError e) {
			// PSSGenMain reports the innermost traversal that the stack of the Java VM ends in
			sub.run().stackRanOut(sub, false);
			throw e;
		}
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 e): "Execution of a consuming action that inputs a buffer
	 * shall not begin until after the execution of the producing action completes".
	 * producer is about to be traversed; an action that inputs the object of one of its
	 * outputs and is solved already has begun before it, and no order is left that
	 * satisfies the rule. An object that an earlier traversal of producer's handle output,
	 * in a loop, was produced for that consumer (see PSSActionInst.isSameHandlePath).
	 */
	private static void rejectConsumedOutputs(PSSActionInst producer) {
		for (PSSInst child : producer.getInsts()) {
			if (!(child instanceof PSSFlowRefInst))
				continue;
			PSSFlowRefInst output = (PSSFlowRefInst) child;
			if (!output.isOutput() || !(output.getVar() instanceof PSSStructInst))
				continue;
			PSSStructInst object = (PSSStructInst) output.getVar();
			PSSFlowRefInst consumed = null;
			boolean produced = false;
			for (PSSFlowRefInst r : object.getReferences()) {
				if (r.getParent() == producer || !(r.getParent() instanceof PSSActionInst))
					continue;
				PSSActionInst other = (PSSActionInst) r.getParent();
				if (!other.isSolved())
					continue;
				if (r.isOutput())
					produced |= producer.isSameHandlePath(other);
				else if (consumed == null)
					consumed = r;
			}
			if (consumed == null || produced)
				continue;
			PSSFlowRefInst source = consumed.getBindWhere() != null ? consumed : output;
			String where = source.getBindWhere() != null ? source.getBindWhere()
				: object.getBindWhere() != null ? object.getBindWhere() : "";
			String text = source.getBindText() != null ? source.getBindText() : object.getBindText();
			PSSMessage.Error("PSS 3.1 Section 9.3.1.1", where + "the execution of an action that inputs a buffer"
				+ " shall not begin until the action that outputs it completes: '" + consumed.getParent().getHierarchyId()
				+ "', whose input '" + consumed.getId() + "' is the object of the output '" + output.getId() + "' of '"
				+ producer.getHierarchyId() + "', is traversed before that action" + (text == null ? "" : ": '" + text + "'"));
		}
	}

	/** Why r, bound to object, may not read it unchanged (see reuse), or null. */
	private static String rejection(PSSFlowRefInst r, PSSStructInst object) {
		PSSFlowDefaults.Conflict c = PSSFlowDefaults.conflictWith(object, r);
		if (c != null)
			return c.text();
		String why = PSSFlowDefaults.holdOn(r);
		if (why != null)
			return why;
		PSSActionInst consumer = (PSSActionInst) r.getParent();
		why = PSSFlowConstraints.firstFalse(consumer, PSSFlowConstraints.decidedOn(consumer, object));
		if (why != null)
			return why;
		return PSSFlowConstraints.noSolution(consumer, object);
	}

	/**
	 * PSS 3.1 Section 14.1 a): infers an action that outputs a new flow object for r, of
	 * a type drawn from the candidates (see candidates). As the action that outputs what
	 * r's action inputs, it is scheduled before r's action (14.1 b) 1)); PSSGen inserts
	 * its traversal at index, right in front of r's action. Its outputs that r does not
	 * read get objects of their own; its inputs are decided when it is reached, as r's
	 * are. A traversal that the activity of an inferred action reaches, also through the
	 * activities of the actions it traverses, continues the chain of that action (see
	 * chainOf), so a chain that the activities of the actions it infers make longer
	 * reaches the limit too.
	 */
	private void infer(PSSTraversal t, PSSFlowRefInst r, int index) {
		PSSInferredActionList list = m_owner.getInferredAction(r.getTypeModel());
		if (list.size() == 0)
			noProducer(r);
		PSSTraversal chain = chainOf(t);
		int depth = chain.getDepth() + 1;
		PSSFlowRefInst origin = chain.getDepth() == 0 ? r : chain.getOrigin();
		if (depth > INFER_DEPTH_LIMIT) {
			PSSMessage.Error("PSS 3.1 Section 14.1", r.getDeclWhere() + "inferencing limit exceeded: the chain of"
				+ " actions inferred for '" + origin.getHierarchyId() + "' reaches its limit of " + INFER_DEPTH_LIMIT
				+ ", and the activity of '" + m_owner.getTypeDecl().getId() + "' needs another action for '"
				+ r.getHierarchyId() + "'" + declText(r));
		}
		IdentityHashMap<PSSFlowRefInst, Integer> counts = countsOf(origin);
		int count = counts.getOrDefault(origin, 0);
		if (count >= INFER_TREE_LIMIT) {
			PSSMessage.Error("PSS 3.1 Section 14.1", r.getDeclWhere() + "inferencing limit exceeded: more than "
				+ INFER_TREE_LIMIT + " actions inferred for '" + origin.getHierarchyId() + "'" + declText(r));
		}
		counts.put(origin, count + 1);

		// the action inferred for an input that statements bound to other references
		// outputs that object
		PSSInst flowobj = r.getVar();
		if (flowobj == null) {
			flowobj = r.getTypeModel().declInst("", true);
			m_owner.addInst(flowobj);
			r.bind(flowobj);
		}

		list = candidates(r, list, (PSSStructInst) flowobj, depth, origin);
		int idx = m_owner.run().random().nextInt(0, list.size()-1);
		PSSInferredAction item = list.get(idx);
		PSSActionModel action_model = item.getAction();
		m_owner.run().log().Info("Infer action: " + action_model.getId());

		PSSActionInst inferred_inst = action_model.declInst(true);
		// An inferred action is traversed without being a child of m_owner, whose solve
		// is complete: its component context starts from that of m_owner.
		inferred_inst.setRun(m_owner.run());
		inferred_inst.setInferringAction(m_owner);
		inferred_inst.setScheduled();
		inferred_inst.setHolder(this);
		PSSFlowRefInst out = (PSSFlowRefInst) inferred_inst.findInstance(item.getRefId(), PSSScope.Context.FLOW_REF);
		out.bind(flowobj);
		PSSFlowEquality.applyOwn(m_owner, inferred_inst);
		inferred_inst.rejectUnsupportedRefs();
		newOutputObjects(inferred_inst);
		m_list.add(index, new PSSTraversal(inferred_inst, depth, origin));
		noteDefaults(inferred_inst);
		m_inert_upto = 0;
	}

	/**
	 * The traversal whose chain an action inferred for t continues: t itself when it is
	 * inferred or no inferred action encloses it, else the traversal of the nearest
	 * inferred action whose activity, directly or through the activities of the actions it
	 * traverses, traverses t. So an inferred action that needs an action of its own type
	 * through the activities of other actions makes its chain longer and reaches the limit.
	 */
	private PSSTraversal chainOf(PSSTraversal t) {
		for (PSSTraversalList list = this; t.getDepth() == 0;) {
			PSSActionInst owner = list.m_owner;
			PSSTraversalList holder = owner.getHolder();
			PSSTraversal outer = holder == null ? null : holder.traversalOf(owner);
			if (outer == null)
				return t;
			if (outer.getDepth() > 0)
				return outer;
			list = holder;
		}
		return t;
	}

	/** The counts of m_inferred of the list that holds the traversal of the action of origin. */
	private IdentityHashMap<PSSFlowRefInst, Integer> countsOf(PSSFlowRefInst origin) {
		PSSTraversalList holder = ((PSSActionInst) origin.getParent()).getHolder();
		return holder == null ? m_inferred : holder.m_inferred;
	}

	/** Stops with the error for an input r for whose type no action type can be inferred. */
	private void noProducer(PSSFlowRefInst r) {
		PSSModel type = r.getTypeModel();
		PSSModel root = m_owner.getTypeDecl();
		while (root.getParent() != null)
			root = root.getParent();
		if (outputs(root, type)) {
			// PSS 3.1 Section 14.2 Example 194 infers an action of another component, which
			// PSSGen does not
			PSSMessage.Error("INFER", r.getDeclWhere() + "cannot infer an action for '" + r.getHierarchyId()
				+ "': no action type in the scope of '" + m_owner.getTypeDecl().getId() + "' outputs '" + type.getId()
				+ "'; action types of other components are not inferred" + declText(r));
		}
		PSSMessage.Error("PSS 3.1 Section 14.1", r.getDeclWhere() + "cannot infer an action for '"
			+ r.getHierarchyId() + "': no action type outputs '" + type.getId() + "'" + declText(r));
	}

	/** True when an action type declared in scope or in a scope inside it outputs type. */
	private static boolean outputs(PSSModel scope, PSSModel type) {
		if (scope.getFlowRef(true, type) != null)
			return true;
		for (PSSModel child : scope.getChildren()) {
			if (outputs(child, type))
				return true;
		}
		return false;
	}

	/**
	 * The candidate types for the action inferred for ref, in the order of the draw:
	 * <ol>
	 * <li>PSS 3.1 Section 13.1.11 h): those whose defaults in effect through their
	 * reference do not contradict the defaults in effect through ref; one whose defaults
	 * cannot be compared with those of ref is left out too, as it is not known to be able
	 * to refer to the object;</li>
	 * <li>Annex E b) 2) iii 1 and v: of those, when the action of ref has constraints that
	 * read nothing but the object, the types whose constraints on their reference do not
	 * provably contradict them (see PSSFlowConstraints.contradicts);</li>
	 * <li>Annex E c): at the depth limit of the chain (INFER_DEPTH_LIMIT), of those, the
	 * types without an input of their own.</li>
	 * </ol>
	 * Each type left out is logged with the reason; the inference stops when none is left.
	 *
	 * @param ref    an input bound to the new object the inferred action is to output
	 * @param list   the action types that output the type of ref
	 * @param object the object of ref
	 * @param depth  the place in its chain of the action to infer
	 * @param origin the input its chain serves
	 * @return the candidates left, in the same order
	 */
	private static PSSInferredActionList candidates(PSSFlowRefInst ref, PSSInferredActionList list,
			PSSStructInst object, int depth, PSSFlowRefInst origin) {
		// per type left out, the reason, as the messages that name several reasons give it
		Map<PSSInferredAction, String> reasons = new IdentityHashMap<PSSInferredAction, String>();
		List<String> contradict = new ArrayList<String>();
		List<String> defaults_reasons = new ArrayList<String>();
		boolean undecided = false;
		int by_defaults = 0;

		// the inputs of the object: ref, and those that statements bound to it before
		List<PSSFlowRefInst> inputs = inputsWith(ref);
		List<PSSFlowDefaults.Resolved> own = new ArrayList<PSSFlowDefaults.Resolved>();
		boolean any_default = false;
		for (PSSFlowRefInst q : inputs) {
			PSSFlowDefaults.Resolved d = PSSFlowDefaults.of(q, q.getHierarchyId());
			own.add(d);
			any_default |= !d.isEmpty();
		}

		PSSInferredActionList left = list;
		if (any_default) {
			left = new PSSInferredActionList();
			for (int i = 0; i < list.size(); i++) {
				PSSInferredAction item = list.get(i);
				PSSFlowDefaults.Conflict c = null;
				PSSFlowRefInst through = ref;
				for (int k = 0; c == null && k < inputs.size(); k++) {
					if (own.get(k).isEmpty())
						continue;
					through = inputs.get(k);
					c = PSSFlowDefaults.compare(own.get(k), PSSFlowDefaults.of(item.getAction(), item.getRefId(), through));
				}
				if (c == null) {
					left.add(item);
					continue;
				}
				String type = "'" + item.getAction().getId() + "'";
				ref.run().log().Info("Infer action: " + type + " is left out for '" + through.getHierarchyId() + "': "
					+ c.text());
				undecided |= c.undecided;
				contradict.add(type + " on '" + c.attribute + "'");
				defaults_reasons.add(type + (c.undecided ? " cannot be compared" : " contradicts") + " on '"
					+ c.attribute + "'");
				reasons.put(item, type + (c.undecided ? " cannot be compared" : " contradicts")
					+ " on the default of '" + c.attribute + "'");
				by_defaults++;
			}
		}

		// Annex E b) 2) ii: the constraints of every action connected to the object
		List<PSSFlowRefInst> by_consumer = new ArrayList<PSSFlowRefInst>();
		List<List<PSSExpressionConstraint>> on_object = new ArrayList<List<PSSExpressionConstraint>>();
		Set<PSSInst> consumers = new HashSet<PSSInst>();
		for (int k = 0; left.size() > 0 && k < inputs.size(); k++) {
			PSSFlowRefInst q = inputs.get(k);
			if (!consumers.add(q.getParent()))
				continue;
			List<PSSExpressionConstraint> on = PSSFlowConstraints.onObject((PSSActionInst) q.getParent(), object);
			if (!on.isEmpty()) {
				by_consumer.add(q);
				on_object.add(on);
			}
		}
		if (!on_object.isEmpty()) {
			PSSInferredActionList kept = new PSSInferredActionList();
			for (int i = 0; i < left.size(); i++) {
				PSSInferredAction item = left.get(i);
				PSSFlowRefInst through = null;
				for (int k = 0; through == null && k < on_object.size(); k++) {
					PSSFlowRefInst q = by_consumer.get(k);
					if (PSSFlowConstraints.contradicts(item.getAction(), item.getRefId(), object, on_object.get(k),
							(PSSActionInst) q.getParent()))
						through = q;
				}
				if (through == null) {
					kept.add(item);
					continue;
				}
				String type = "'" + item.getAction().getId() + "'";
				ref.run().log().Info("Infer action: " + type + " is left out for '" + through.getHierarchyId()
					+ "': its constraints on '" + item.getRefId() + "' and those on the input cannot hold together");
				reasons.put(item, type + " contradicts the constraints on the input");
			}
			left = kept;
		}

		if (left.size() == 0) {
			if (reasons.size() == by_defaults) {
				String why = undecided
					? "contradict those of the reference or cannot be compared with them: "
						+ String.join(", ", defaults_reasons)
					: "contradict those of the reference: " + String.join(", ", contradict);
				PSSMessage.Error("PSS 3.1 Section 13.1.11", ref.getDeclWhere() + "cannot infer an action for '"
					+ ref.getHierarchyId() + "' of type '" + ref.getTypeModel().getId() + "': the default constraints"
					+ " of every candidate " + why + declText(ref));
			}
			PSSMessage.Error("PSS 3.1 Section 14.3", ref.getDeclWhere() + "cannot infer an action for '"
				+ ref.getHierarchyId() + "' of type '" + ref.getTypeModel().getId() + "': every candidate is left out: "
				+ String.join(", ", inOrder(list, reasons)) + declText(ref));
		}

		if (depth < INFER_DEPTH_LIMIT)
			return left;
		PSSInferredActionList terminating = new PSSInferredActionList();
		for (int i = 0; i < left.size(); i++) {
			if (!left.get(i).getAction().hasInput())
				terminating.add(left.get(i));
		}
		if (terminating.size() == 0) {
			String limit = ref.getDeclWhere() + "inferencing limit exceeded: the chain of actions inferred for '"
				+ origin.getHierarchyId() + "' reaches its limit of " + INFER_DEPTH_LIMIT + ", and ";
			List<String> left_out = new ArrayList<String>();
			for (int i = 0; i < list.size(); i++) {
				PSSInferredAction item = list.get(i);
				if (!item.getAction().hasInput())
					left_out.add(reasons.get(item));
			}
			if (left_out.isEmpty()) {
				PSSMessage.Error("PSS 3.1 Section 14.1", limit + "no action type outputs '" + ref.getTypeModel().getId()
					+ "' without an input of its own" + declText(ref));
			}
			PSSMessage.Error("PSS 3.1 Section 14.1", limit + "every action type that outputs '"
				+ ref.getTypeModel().getId() + "' without an input of its own is left out: " + String.join(", ", left_out)
				+ declText(ref));
		}
		return terminating;
	}

	/** The reasons of the types of list that have one, in the order of list. */
	private static List<String> inOrder(PSSInferredActionList list, Map<PSSInferredAction, String> reasons) {
		List<String> out = new ArrayList<String>();
		for (int i = 0; i < list.size(); i++) {
			String why = reasons.get(list.get(i));
			if (why != null)
				out.add(why);
		}
		return out;
	}

	/** ": '<declaration>'" of ref for the end of a message, or "" when it has none. */
	private static String declText(PSSFlowRefInst ref) {
		return ref.getDeclText() == null ? "" : ": '" + ref.getDeclText() + "'";
	}

	public void execute_kind(PSSExecKind kind) {
		for (int i=0; i<m_list.size(); i++) {
			PSSTraversal t = m_list.get(i);
			PSSActionInst sub_ah = t.getInst();
			sub_ah.execute_kind(kind);
		}
	}

	/**
	 * PSS 3.1 Section 11.3.1.1 a) and 13.4.8: an activity expression is evaluated at its
	 * point in the flow, after the traversals in front of it. Traverses, in their order,
	 * the sub-actions recorded so far, so that the expression reads the values they were
	 * solved and assigned. While the activity is evaluated, stops in front of a
	 * sub-action that still has an unbound flow object, which a later bind may name.
	 */
	public void traversePending() {
		traverseUpTo(null, true);
	}

	/**
	 * The index in m_list up to which pendingIsInert found every recorded sub-action
	 * inert, so that it examines each one once; 0 once m_list is reordered or an inferred
	 * action is put into it
	 */
	private int m_inert_upto;

	/** whether the default constraints of a recorded sub-action call a function or a method */
	private boolean m_default_calls;

	/** Records whether the default constraints of sub, a recorded sub-action, call anything. */
	private void noteDefaults(PSSActionInst sub) {
		if (!((PSSActionModel) sub.getTypeDecl()).getDefaultConstraint().callFree()
				|| !sub.getDefaultConstraintList().callFree())
			m_default_calls = true;
	}

	/**
	 * Whether traversePending would solve only sub-actions whose solves leave every value
	 * outside them as it is (PSSActionInst.solveIsInert), none of them ordered by a
	 * schedule statement, and the default constraints of every recorded sub-action call
	 * nothing: a solve applies the defaults of the other references to its flow objects
	 * (PSS 3.1 Section 13.1.11 h)), those of sub-actions behind the ones it solves
	 * included. An activity expression that reads no value of those sub-actions then
	 * reads the same values whether they are solved before it or after it.
	 *
	 * @return whether the pending sub-actions are inert
	 */
	public boolean pendingIsInert() {
		if (m_evaluated || m_default_calls)
			return false;
		int i = Math.max(m_traversed, m_inert_upto);
		for (; i < m_list.size() && !hasUnboundRef(i); i++) {
			PSSTraversal t = m_list.get(i);
			if (m_scheduled.containsKey(t) || !t.getInst().solveIsInert())
				return false;
		}
		m_inert_upto = i;
		return true;
	}

	/**
	 * PSS 3.1 Section 13.4.8: an activity expression may read the fields of a
	 * sub-action handle that the activity has already traversed. Traverses, in their
	 * order, the sub-actions recorded so far up to and including handle, so that its
	 * fields exist and hold their solved values. A sub-action that is traversed here
	 * is not traversed again by {@link #traverse()}.
	 *
	 * @param handle a sub-action handle
	 * @return {@code false} when handle is not recorded, or when, while the activity is
	 *         evaluated, a sub-action up to it still has an unbound flow object, which a
	 *         later bind may name
	 */
	public boolean traverseThrough(PSSActionInst handle) {
		for (int i = 0; i < m_list.size(); i++) {
			if (m_list.get(i).getInst() == handle) {
				PSSTraversal t = m_list.get(i);
				if (!m_evaluated) {
					for (int j = m_traversed; j <= i; j++) {
						if (hasUnboundRef(j))
							return false;
					}
				}
				traverseUpTo(t, true);
				// A schedule statement may put a sub-action with an unbound flow object in
				// front of handle, and the traversal stops there.
				return t.m_started;
			}
		}
		return false;
	}

	/**
	 * Traverses, in order, the recorded sub-actions from the first one not yet traversed
	 * up to and including last, or all of them when last is null. Each one reads a handle
	 * as its most recent traversal in front of it, as when all are traversed after the
	 * activity; when the activity is still being evaluated, the most recently recorded
	 * traversal of each handle is put back in its place afterwards, for the activity
	 * statements that follow.
	 *
	 * @param last       the last traversal to traverse, or null
	 * @param bound_only while the activity is evaluated, stop in front of a sub-action
	 *                   that has an unbound flow object
	 */
	private void traverseUpTo(PSSTraversal last, boolean bound_only) {
		boolean decide = !bound_only || m_evaluated;
		orderScheduled();
		if (reached(last) || (!decide && hasUnboundRef(m_traversed)))
			return;
		// A sub-action whose solve reads a handle not yet traversed traverses up to it
		// from inside this loop; the handles keep the places this loop gives them.
		boolean outer = !m_traversing;
		m_traversing = true;
		if (outer) {
			for (PSSActionInst h : m_handles)
				h.takeSolvedPlace();
		}
		while (!reached(last)) {
			if (decide) {
				if (resolveInputs(m_traversed))
					continue;
			} else if (hasUnboundRef(m_traversed)) {
				break;
			}
			start(m_list.get(m_traversed++));
			orderScheduled();
		}
		if (outer) {
			for (PSSActionInst h : m_handles)
				h.takeRecordedPlace();
			m_traversing = false;
		}
	}

	/** True when every traversal is started, or last is. */
	private boolean reached(PSSTraversal last) {
		return m_traversed >= m_list.size() || last != null && last.m_started;
	}

	/**
	 * Whether the sub-action at index has a reference that is unbound, or an input that
	 * is not bound to an output (see isUndecided): its object is decided once the activity
	 * is evaluated, so the action is not solved before.
	 */
	private boolean hasUnboundRef(int index) {
		for (PSSInst child : m_list.get(index).getInst().getInsts()) {
			if (child instanceof PSSFlowRefInst
					&& (!((PSSFlowRefInst) child).isBound() || isUndecided((PSSFlowRefInst) child)))
				return true;
		}
		return false;
	}
}
