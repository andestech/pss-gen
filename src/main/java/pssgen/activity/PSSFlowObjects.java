package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSModel;
import pssgen.util.PSSRun;

/**
 * The outputs of the completed actions of one run, which an input that no bind statement
 * names may reuse (PSS 3.1 Section 14.1 b): "an action ... explicitly traversed or
 * inferred" whose output is available makes an inference unnecessary). An action is
 * completed when its traversal, its sub-actions included, ends; PSSGen solves one action
 * at a time in the order of the output, so a completed action is scheduled before every
 * action traversed after it, and an action is never completed while its own inputs are
 * decided.
 */
public final class PSSFlowObjects {

	/** One output of a completed action, with the object it referred to then. */
	private static final class Entry {
		final PSSFlowRefInst ref;
		final PSSStructInst object;
		/** false once the object is completed again, by a later entry */
		boolean current = true;
		/** the consumers it was not read by and that are logged, see firstRejection */
		Set<Consumer> rejected;

		Entry(PSSFlowRefInst ref, PSSStructInst object) {
			this.ref = ref;
			this.object = object;
		}
	}

	/**
	 * @param run a run
	 * @return the outputs of the completed actions of run
	 */
	public static PSSFlowObjects of(PSSRun run) {
		return run.state(PSSFlowObjects.class, PSSFlowObjects::new);
	}

	/**
	 * An input as the reuse checks see it: the reference of an action type, with the
	 * constraints and defaults of a traversal statement, which the traversals of the
	 * statement share.
	 */
	private static final class Consumer {
		private final List<Object> parts = new ArrayList<Object>();

		Consumer(PSSFlowRefInst input) {
			PSSActionInst action = (PSSActionInst) input.getParent();
			parts.add(action.getTypeDecl());
			parts.add(input.getId());
			for (int i = 0; i < action.getConstraintList().size(); i++)
				parts.add(action.getConstraintList().get(i));
			for (int i = 0; i < action.getDefaultConstraintList().size(); i++)
				parts.add(action.getDefaultConstraintList().get(i));
		}

		@Override
		public boolean equals(Object o) {
			if (!(o instanceof Consumer) || ((Consumer) o).parts.size() != parts.size())
				return false;
			for (int i = 0; i < parts.size(); i++) {
				Object a = parts.get(i), b = ((Consumer) o).parts.get(i);
				if (a instanceof String ? !a.equals(b) : a != b)
					return false;
			}
			return true;
		}

		@Override
		public int hashCode() {
			int h = 1;
			for (Object p : parts)
				h = 31 * h + (p instanceof String ? p.hashCode() : System.identityHashCode(p));
			return h;
		}
	}

	/** per object type, the entries in completion order */
	private final IdentityHashMap<PSSModel, List<Entry>> m_available = new IdentityHashMap<PSSModel, List<Entry>>();
	/** per object, its current entry */
	private final IdentityHashMap<PSSStructInst, Entry> m_current = new IdentityHashMap<PSSStructInst, Entry>();

	/**
	 * Records the outputs of inst, whose traversal has ended. An object recorded before,
	 * output again by another traversal of the same handle, becomes the most recent.
	 *
	 * @param inst an action instance
	 */
	public void completed(PSSActionInst inst) {
		for (PSSInst child : inst.getInsts()) {
			if (!(child instanceof PSSFlowRefInst))
				continue;
			PSSFlowRefInst ref = (PSSFlowRefInst) child;
			if (!ref.isOutput() || !(ref.getVar() instanceof PSSStructInst))
				continue;
			PSSStructInst object = (PSSStructInst) ref.getVar();
			Entry old = m_current.get(object);
			if (old != null)
				old.current = false;
			Entry e = new Entry(ref, object);
			m_current.put(object, e);
			m_available.computeIfAbsent(object.getTypeModel(), k -> new ArrayList<Entry>()).add(e);
		}
	}

	/**
	 * The outputs to objects of type, most recently completed first, each one that still
	 * refers to the object it was completed with.
	 *
	 * @param type a flow object type
	 * @return the outputs
	 */
	public List<PSSFlowRefInst> available(PSSModel type) {
		List<Entry> list = m_available.get(type);
		if (list == null)
			return Collections.emptyList();
		List<PSSFlowRefInst> out = new ArrayList<PSSFlowRefInst>();
		for (int i = list.size() - 1; i >= 0; i--) {
			Entry e = list.get(i);
			if (e.current && e.ref.getVar() == e.object)
				out.add(e.ref);
		}
		return out;
	}

	/**
	 * Tells whether output, which input does not read, is so for the first time for the
	 * traversals of the statement of input: the traversals of one statement in a loop
	 * would each give the same line for every output tried.
	 *
	 * @param output an output that available returned
	 * @param input  the input that does not read it
	 * @return true the first time
	 */
	public boolean firstRejection(PSSFlowRefInst output, PSSFlowRefInst input) {
		Entry e = m_current.get((PSSStructInst) output.getVar());
		if (e == null || e.ref != output)
			return true;
		if (e.rejected == null)
			e.rejected = new HashSet<Consumer>();
		return e.rejected.add(new Consumer(input));
	}

	/**
	 * Tells whether the object of output may be read unchanged by another input: nothing
	 * solves it again. It is solved again by an action that takes part in the scenario,
	 * refers to it through a reference that does not read it unchanged (see
	 * PSSFlowRefInst.isFixed) and is not solved yet, which includes an action traversed
	 * whose solve is still in progress, and by a traversal of the producer's handle that
	 * is not solved yet. Neither can be known before the activity that holds the
	 * producer's traversal is evaluated: a bind statement after a statement that reads a
	 * value may still name the output, and a traversal statement may still record the
	 * handle again.
	 *
	 * @param output an output of a completed action
	 * @return true when no solve of the object is still to come
	 */
	public boolean isEligible(PSSFlowRefInst output) {
		PSSActionInst producer = (PSSActionInst) output.getParent();
		PSSTraversalList holder = producer.getHolder();
		if (holder != null && !holder.isEvaluated())
			return false;
		for (PSSActionInst t : producer.getTraversals()) {
			if (!t.isSolved())
				return false;
		}
		for (PSSFlowRefInst q : ((PSSStructInst) output.getVar()).getReferences()) {
			PSSInst a = q.getParent();
			if (a instanceof PSSActionInst && ((PSSActionInst) a).isInScenario() && !((PSSActionInst) a).isSolved()
					&& !q.isFixed())
				return false;
		}
		return true;
	}
}
