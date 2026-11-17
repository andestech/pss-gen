package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSExecKind;
import pssgen.solver.PSSFlowDefaults;
import pssgen.util.PSSMessage;

public class PSSTraversalList {
	ArrayList <PSSTraversal> m_list;
	boolean contain_flow_action;
	/** the action instance whose sub-actions these are */
	private final PSSActionInst m_owner;
	/**
	 * The number of sub-actions at the head of m_list that are traversed. Those traversed
	 * while the activity is still being evaluated keep their place when it is scheduled.
	 */
	private int m_traversed;
	/** the handles that a traversed sub-action is a traversal of */
	private final Set<PSSActionInst> m_handles = new LinkedHashSet<PSSActionInst>();
	/** whether a traversal of the sub-actions is in progress */
	private boolean m_traversing;

	public PSSTraversalList(PSSActionInst owner) {
		m_list = new ArrayList <PSSTraversal>();
		m_owner = owner;
	}

	public void add(PSSTraversal t) {
		t.getInst().setScheduled();
		m_list.add(t);
	}

	public void addSequence(PSSActionInst inst) {
		inst.setScheduled();
		PSSTraversal t = new PSSTraversal(inst);
		if (m_list.size() != 0) {
			PSSTraversal last = m_list.get(m_list.size() - 1);
			t.addDependency(last);
		}
		m_list.add(t);
	}

	int size() {
		return m_list.size();
	}

	private int nextIndex() {
		ArrayList<Integer> candidate = new ArrayList<Integer>();

		for (int i=0; i<m_list.size(); i++) {
			PSSTraversal t = m_list.get(i);
			boolean resolved = true;
			for (int j=0; j<t.getDependencySize(); j++) {
				PSSTraversal dep_t = t.getDependencyTraversal(j);
				if (m_list.contains(dep_t)) {
					resolved = false;
					break;
				}
			}
			if (resolved) {
				candidate.add(i);
			}
		}
		if (candidate.size() == 0) {
			PSSMessage.Error("DEP", "Cannot resolve action dependency");
			return 0;
		}
		else if (candidate.size() == 1) {
			return candidate.get(0);
		}
		else {
			int idx = m_owner.run().random().nextInt(0, candidate.size()-1);
			return candidate.get(idx);
		}

	}

	void schedule() {
		// The sub-actions already traversed are solved first, so they stay first and in
		// order: none of them waits for an inferred action, since none had an unbound
		// flow object when it was traversed.
		ArrayList<PSSTraversal> sched_list = new ArrayList<PSSTraversal>(m_list.subList(0, m_traversed));
		m_list.subList(0, m_traversed).clear();

		int retry = 0;

		while (m_list.size() != 0) {
			int idx = nextIndex();
			PSSTraversal t = m_list.get(idx);;
			m_list.remove(idx);
			sched_list.add(t);

		}
		m_list = sched_list;

	}

	public void traverse() {
		if (contain_flow_action) {
			schedule();	// TODO: Fix performance issue
		}
		traverseUpTo(m_list.size(), false);
	}

	public void inferSubAction(PSSActionInst parent_inst) {
		for (int i=0; i<m_list.size(); i++) {
			PSSTraversal t = m_list.get(i);
			PSSActionInst sub_ah = t.getInst();
			sub_ah.rejectUnsupportedRefs();
			PSSUnboundRefList list = sub_ah.getUnboundRefList();

			for (int j=0; j<list.size(); j++) {
				PSSUnboundRef uref = list.get(j);
				inferAction(parent_inst, t, uref);
			}
		}
	}

	private void declInferredAction(
		PSSActionInst parent_inst,
		PSSTraversal t,
		PSSInferredAction item,
		PSSInst flowobj
	) {
		PSSActionModel action_model = item.getAction();
		parent_inst.run().log().Info("Infer action: " + action_model.getId());

		PSSActionInst inferred_inst = action_model.declInst(true);
		// An inferred action is traversed without being a child of parent_inst.
		inferred_inst.setRun(parent_inst.run());
		inferred_inst.setInferringAction(parent_inst);
		PSSTraversal inferred_t = new PSSTraversal(inferred_inst);
		inferred_inst.setScheduled();
		m_list.add(inferred_t);

		PSSFlowRefInst uref2 = (PSSFlowRefInst) inferred_inst.findInstance(item.getRefId(), PSSScope.Context.FLOW_REF);
		uref2.bind(flowobj);

		// the inferred action is a producer: the sub-action waits for it
		t.addDependency(inferred_t);
	}

	public void inferAction(PSSActionInst parent_inst, PSSTraversal t, PSSUnboundRef uref) {
		if (uref.isOutput()) {
			// PSS 3.1 Section 14.1 a): an action is inferred for an input that is not
			// bound, and 9.3.1.1 d): a buffer object may be the input of zero actions, so
			// an output that nothing reads gets an object of its own and no consumer
			// (stream references stop before this, see rejectUnsupportedRefs)
			PSSInst flowobj = uref.getTypeModel().declInst("", true);
			parent_inst.addInst(flowobj);
			uref.bind(flowobj);
			return;
		}
		PSSInferredActionList list = parent_inst.getInferredAction(uref.getTypeModel());
		if (list.size() > 0) {
			contain_flow_action = true;
			PSSInst flowobj = uref.getTypeModel().declInst("", true);
			parent_inst.addInst(flowobj);
			uref.bind(flowobj);

			list = candidates(uref.getRef(), list);
			int idx = parent_inst.run().random().nextInt(0, list.size()-1);
			PSSInferredAction item = list.get(idx);
			declInferredAction(parent_inst, t, item, flowobj);
		}
		else {
			PSSMessage.Error("INFER", "cannot infer action for " + uref.getTypeId());
		}
	}

	/**
	 * PSS 3.1 Section 13.1.11 h): the candidate types whose reference can refer to the
	 * object of ref, which are those whose defaults in effect through that reference do
	 * not contradict the defaults in effect through ref. A candidate whose defaults cannot
	 * be compared with those of ref is left out too: it is not known to be able to refer
	 * to the object. Each candidate left out is logged with the reason; the inference
	 * stops when none is left.
	 *
	 * @param ref  a reference bound to the object the inferred action is to refer to
	 * @param list the candidate types, in the order of the draw
	 * @return the candidates left, in the same order
	 */
	private static PSSInferredActionList candidates(PSSFlowRefInst ref, PSSInferredActionList list) {
		PSSFlowDefaults.Resolved own = PSSFlowDefaults.of(ref, ref.getHierarchyId());
		if (own.isEmpty())
			return list;
		PSSInferredActionList left = new PSSInferredActionList();
		List<String> contradict = new ArrayList<String>();
		List<String> reasons = new ArrayList<String>();
		boolean undecided = false;
		for (int i = 0; i < list.size(); i++) {
			PSSInferredAction item = list.get(i);
			PSSFlowDefaults.Conflict c = PSSFlowDefaults.compare(own,
				PSSFlowDefaults.of(item.getAction(), item.getRefId(), ref));
			if (c == null) {
				left.add(item);
				continue;
			}
			String type = "'" + item.getAction().getId() + "'";
			ref.run().log().Info("Infer action: " + type + " is left out for '" + ref.getHierarchyId() + "': "
				+ c.text());
			undecided |= c.undecided;
			contradict.add(type + " on '" + c.attribute + "'");
			reasons.add(type + (c.undecided ? " cannot be compared" : " contradicts") + " on '" + c.attribute + "'");
		}
		if (left.size() == 0) {
			String why = undecided
				? "contradict those of the reference or cannot be compared with them: " + String.join(", ", reasons)
				: "contradict those of the reference: " + String.join(", ", contradict);
			PSSMessage.Error("PSS 3.1 Section 13.1.11", ref.getDeclWhere() + "cannot infer an action for '"
				+ ref.getHierarchyId() + "' of type '" + ref.getTypeModel().getId() + "': the default constraints"
				+ " of every candidate " + why + declText(ref));
		}
		return left;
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
	 * solved and assigned. Stops in front of a sub-action that still has an unbound flow
	 * object, which a later bind or inference fills.
	 */
	public void traversePending() {
		traverseUpTo(m_list.size(), true);
	}

	/**
	 * PSS 3.1 Section 13.4.8: an activity expression may read the fields of a
	 * sub-action handle that the activity has already traversed. Traverses, in their
	 * order, the sub-actions recorded so far up to and including handle, so that its
	 * fields exist and hold their solved values. A sub-action that is traversed here
	 * is not traversed again by {@link #traverse()}.
	 *
	 * @param handle a sub-action handle
	 * @return {@code false} when handle is not recorded, or when a sub-action up to it
	 *         still has an unbound flow object, which a later bind or inference fills
	 */
	public boolean traverseThrough(PSSActionInst handle) {
		for (int i = 0; i < m_list.size(); i++) {
			if (m_list.get(i).getInst() == handle) {
				for (int j = m_traversed; j <= i; j++) {
					if (hasUnboundRef(j))
						return false;
				}
				traverseUpTo(i + 1, true);
				return true;
			}
		}
		return false;
	}

	/**
	 * Traverses, in order, the recorded sub-actions from the first one not yet traversed
	 * up to, not including, end. Each one reads a handle as its most recent traversal in
	 * front of it, as when all are traversed after the activity; when the activity is
	 * still being evaluated, the most recently recorded traversal of each handle is put
	 * back in its place afterwards, for the activity statements that follow.
	 *
	 * @param end        the index after the last sub-action to traverse
	 * @param bound_only stop in front of a sub-action that has an unbound flow object
	 */
	private void traverseUpTo(int end, boolean bound_only) {
		if (m_traversed >= end || (bound_only && hasUnboundRef(m_traversed)))
			return;
		// A sub-action whose solve reads a handle not yet traversed traverses up to it
		// from inside this loop; the handles keep the places this loop gives them.
		boolean outer = !m_traversing;
		m_traversing = true;
		if (outer) {
			for (PSSActionInst h : m_handles)
				h.takeSolvedPlace();
		}
		while (m_traversed < end && !(bound_only && hasUnboundRef(m_traversed))) {
			PSSActionInst sub = m_list.get(m_traversed++).getInst();
			if (sub.getTraversedHandle() != null)
				m_handles.add(sub.getTraversedHandle());
			sub.takeHandlePlaceToTraverse();
			((PSSActionModel) sub.getTypeDecl()).traverse(sub);
		}
		if (outer) {
			for (PSSActionInst h : m_handles)
				h.takeRecordedPlace();
			m_traversing = false;
		}
	}

	private boolean hasUnboundRef(int index) {
		return m_list.get(index).getInst().getUnboundRefList().size() > 0;
	}
}
