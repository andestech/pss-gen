package pssgen.inst;

import java.util.*;

import pssgen.activity.PSSInferredActionList;
import pssgen.activity.PSSTraversalList;
import pssgen.activity.PSSUnboundRef;
import pssgen.activity.PSSUnboundRefList;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSTypeCategory;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;

public class PSSActionInst extends PSSInst {

	PSSTraversalList m_sub_list;
	ArrayList<PSSActionInst> m_dependency;

	// inline constraints
	PSSConstraintList m_c_list;

	/** the built-in field comp, the component context of this action */
	private final PSSComponentRefInst m_comp;

	/**
	 * for an inferred action: the action in whose activity the inference completes the
	 * scenario, whose context the context of this one is searched from
	 */
	private PSSActionInst m_inferring;

	public PSSActionInst(String id, String type, PSSModel type_decl) {
		super(id, type, type_decl, false);
		m_sub_list = new PSSTraversalList(this);
		m_c_list = new PSSConstraintList();

		// Declare the built-in field "comp" associated with an action. The field comp
		// cannot be assigned by the user. The target of comp shall be decided when this
		// action is traversed (see PSSComponentRefInst).
		m_comp = new PSSComponentRefInst("comp");
		m_comp.setReadOnly(true);
		addInst(m_comp);
	}

	/**
	 * Returns the built-in field comp of this action.
	 *
	 * @return the component context of this action
	 */
	public PSSComponentRefInst comp() {
		return m_comp;
	}

	/**
	 * Chooses the component context of this action, when it is traversed (PSS 3.1
	 * Section 11.3.1.1 f)).
	 */
	public void chooseContext() {
		m_comp.chooseContext();
	}

	/**
	 * Records the action in whose activity the inference of this action completes the
	 * scenario.
	 *
	 * @param inferring the action
	 */
	public void setInferringAction(PSSActionInst inferring) {
		m_inferring = inferring;
	}

	/**
	 * Returns the action in whose activity the inference of this action completes the
	 * scenario.
	 *
	 * @return the action, or null for an action that is not inferred
	 */
	public PSSActionInst getInferringAction() {
		return m_inferring;
	}

	/**
	 * An inferred action is the child of no instance. It is named as a sub-action of the
	 * action whose activity it completes, where an explicit traversal of its type would
	 * be.
	 */
	@Override
	public String getMessageId() {
		if (getParent() == null && m_inferring != null)
			return m_inferring.getMessageId() + "." + getId();
		return super.getMessageId();
	}

	/** whether a traversal list holds this instance, to be traversed */
	private boolean m_scheduled;

	/**
	 * the flow objects the bind statements of this action's activity bound references to,
	 * in the order first bound, each once
	 */
	private Set<PSSStructInst> m_bound_objects;

	/**
	 * Records a flow object that a bind statement of this action's activity bound
	 * references to, whose references are compared when the evaluation of the activity is
	 * complete. An object recorded before is not recorded again, so a bind statement
	 * evaluated again in a repeat body adds no comparison.
	 *
	 * @param object the flow object
	 */
	public void addBoundObject(PSSStructInst object) {
		if (m_bound_objects == null)
			m_bound_objects = new LinkedHashSet<PSSStructInst>();
		m_bound_objects.add(object);
	}

	/**
	 * Returns the flow objects recorded by addBoundObject, in order, and empties the record.
	 *
	 * @return the flow objects
	 */
	public List<PSSStructInst> takeBoundObjects() {
		List<PSSStructInst> objects = m_bound_objects == null ? Collections.<PSSStructInst>emptyList()
			: new ArrayList<PSSStructInst>(m_bound_objects);
		m_bound_objects = null;
		return objects;
	}

	/** the code and the text of the first hierarchical bind finding of this action's activity, or null */
	private String[] m_hierarchical_bind;

	/**
	 * Records an error about a bind statement of this action's activity that names a
	 * reference of this action itself (PSS 3.1 Section 11.10). It is raised by
	 * reportHierarchicalBind, after the references the bind statements made one object
	 * are compared, so that a contradiction of their defaults, which PSS 3.1 Section
	 * 13.1.11 h) requires to be flagged, is reported first. Only the first is kept.
	 *
	 * @param code the message code
	 * @param text the message text
	 */
	public void recordHierarchicalBind(String code, String text) {
		if (m_hierarchical_bind == null)
			m_hierarchical_bind = new String[] { code, text };
	}

	/** Raises the error recorded by recordHierarchicalBind, if any. */
	public void reportHierarchicalBind() {
		if (m_hierarchical_bind != null)
			PSSMessage.Error(m_hierarchical_bind[0], m_hierarchical_bind[1]);
	}

	/** Stops with [UNSUPPORTED] when a flow object reference of this action is to a stream or a state object. */
	public void rejectUnsupportedRefs() {
		for (PSSInst inst : getInsts()) {
			if (inst instanceof PSSFlowRefInst)
				((PSSFlowRefInst) inst).rejectUnsupportedKind();
		}
	}

	/** Records that a traversal list holds this instance, to be traversed. */
	public void setScheduled() {
		m_scheduled = true;
	}

	/** the traversal list that holds this instance, or null */
	private PSSTraversalList m_holder;

	/**
	 * Records the traversal list that holds this instance.
	 *
	 * @param holder the list
	 */
	public void setHolder(PSSTraversalList holder) {
		m_holder = holder;
	}

	/** @return the traversal list that holds this instance, or null for one no list holds */
	public PSSTraversalList getHolder() {
		return m_holder;
	}

	/**
	 * Records that the activity of this action is evaluated: every bind statement of it
	 * has bound its references, and every traversal statement has recorded its traversal.
	 */
	public void activityEvaluated() {
		m_sub_list.setEvaluated();
	}

	/**
	 * Tells whether this instance takes part in the scenario: it is traversed, or a
	 * traversal list holds it, to be traversed. An action handle that no traversal
	 * statement has reached does not.
	 *
	 * @return {@code true} if this instance is traversed or to be traversed
	 */
	public boolean isInScenario() {
		return m_scheduled || isTraversed();
	}

	/** whether the solve and post_solve of this instance are complete */
	private boolean m_solve_done;

	/** Records that the solve and post_solve of this instance are complete. */
	public void setSolved() {
		m_solve_done = true;
	}

	/**
	 * Tells whether the fields of this instance hold their final values: its solve and
	 * post_solve are complete. A traversed action whose solve reads a handle traverses
	 * other actions from inside its solve, so it is traversed before it is solved.
	 *
	 * @return {@code true} once the solve and post_solve are complete
	 */
	public boolean isSolved() {
		return m_solve_done;
	}

	@Override
	public void addSequentialTraversal(PSSActionInst inst) {
		m_sub_list.addSequence(inst);
	}

	@Override
	public void flushTraversals() {
		m_sub_list.traversePending();
	}

	@Override
	public PSSTraversalList recordedTraversals() {
		return m_sub_list;
	}

	@Override
	public void traverseSubAction() {
		m_sub_list.traverse();
	}

	@Override
	public void inferSubAction() {
		m_sub_list.inferSubAction();
	}

	public PSSInferredActionList getInferredAction(PSSModel flow_data_type) {
		return getTypeDecl().getInferredAction(flow_data_type);
	}

	public PSSUnboundRefList getUnboundRefList() {
		PSSUnboundRefList list = new PSSUnboundRefList();

		for (int i = 0; i < getInsts().size(); i++) {
			PSSInst inst = getInsts().get(i);
			if (inst instanceof PSSFlowRefInst) {
				PSSFlowRefInst ref = (PSSFlowRefInst) inst;
				if (!ref.isBound()) {
					PSSUnboundRef uref = new PSSUnboundRef(ref);
					list.add(uref);
				}
			}
		}

		return list;
	}

	@Override
	public void collectConstraint(PSSSolver solver) {
		// Child
		for (int i = 0; i < getInsts().size(); i++) {
			PSSInst inst = getInsts().get(i);
			solver.add(inst);
		}
	}

	public void addConstraint(PSSConstraintList c_list) {
		for (int i = 0; i < c_list.size(); i++) {
			PSSConstraint c = c_list.get(i);
			m_c_list.add(c);
		}
	}

	@Override
	public PSSConstraintList getConstraintList() {
		return m_c_list;
	}

	@Override
	public void execute_kind(PSSExecKind kind) {
		getTypeDecl().getTargetCode(this, kind);
		m_sub_list.execute_kind(kind);
	}

	@Override
	public void execute() {
		execute_kind(PSSExecKind.header);
		execute_kind(PSSExecKind.declaration);
		execute_kind(PSSExecKind.body);
	}

	@Override
	public void randomize() {
		for (int i = 0; i < getInsts().size(); i++) {
			PSSInst var = getInsts().get(i);

			if (var instanceof PSSActionInst) {
				; // Sub-action is randomized when it is to be traversed
			} else {
				var.randomize();
			}
		}
	}

	@Override
	public PSSRefVal toVal() {
		return new PSSRefVal(new PSSRefModel(PSSTypeCategory.ACTION), this);
	}

	/**
	 * Traverses the sub-actions this action's activity has recorded, in order, up to
	 * and including sub (see {@link PSSTraversalList#traverseThrough}).
	 *
	 * @param sub a sub-action handle of this action
	 * @return {@code true} if sub has been traversed
	 */
	public boolean traverseRecorded(PSSActionInst sub) {
		return m_sub_list.traverseThrough(sub);
	}

	/** the default constraints of the in-line constraints of this action's traversals */
	private final PSSConstraintList m_def_c_list = new PSSConstraintList();

	/**
	 * Adds the default constraints of an in-line {@code with} block of a traversal of
	 * this action (PSS 3.1 Section 13.1.4).
	 *
	 * @param c_list the default constraints
	 */
	public void addDefaultConstraint(PSSConstraintList c_list) {
		for (int i = 0; i < c_list.size(); i++)
			m_def_c_list.add(c_list.get(i));
	}

	public PSSConstraintList getDefaultConstraintList() {
		return m_def_c_list;
	}

	/** the handle field instance this instance traverses, which is this unless retraversed */
	private PSSActionInst m_handle = this;
	/** for a handle field instance: the instance of its traversals now in the field */
	private PSSActionInst m_current = this;
	/** whether an activity has recorded a traversal of this instance */
	private boolean m_recorded;
	/** for a handle field instance: the instances its traversals recorded, in order */
	private List<PSSActionInst> m_traversals;
	/** the scope of the activity statement that traverses this instance, or null */
	private PSSInst m_traversal_scope;
	/** for a handle field instance: the initializer list of its declaration, or null */
	private List<PSSActionInitializer> m_decl_init;
	/** the initializer list of the traversal statement that traverses this instance, or null */
	private List<PSSActionInitializer> m_trav_init;
	/** the sub-action handles made before the traversal of this instance (see subHandle), by name */
	private Map<String, PSSActionInst> m_early_handles;
	/**
	 * for a handle field instance: the paths, through a sub-action handle, of the flow
	 * object references that bind statements name below its traversals, each with such a
	 * reference of one traversal (see recordBoundPath)
	 */
	private Map<String, PSSFlowRefInst> m_bound_paths;

	/**
	 * Returns the sub-action handle id of this action. An action holds its handle fields
	 * once it is traversed (PSSActionModel.declInst), but a bind statement outside it can
	 * name a flow object reference of one of its sub-actions before (PSS 3.1 Sections
	 * 11.8.3 and 11.9.1): the handle is then made now, and the traversal of this instance
	 * takes it as its field (takeBoundHandle).
	 *
	 * @param id a name
	 * @return the handle, or null when id is no action handle field of this action
	 *         declared without dimensions
	 */
	public PSSActionInst subHandle(String id) {
		PSSInst child = findChild(id);
		if (child != null || isTraversed())
			return child instanceof PSSActionInst ? (PSSActionInst) child : null;
		if (m_early_handles == null)
			m_early_handles = new LinkedHashMap<String, PSSActionInst>();
		PSSActionInst handle = m_early_handles.get(id);
		if (handle == null && getTypeDecl() instanceof PSSActionModel) {
			handle = ((PSSActionModel) getTypeDecl()).newHandle(this, id);
			if (handle != null) {
				holdUnlisted(handle);
				m_early_handles.put(id, handle);
			}
		}
		return handle;
	}

	/**
	 * Removes the sub-action handle id that subHandle made before the traversal of this
	 * instance, which the traversal takes as its field.
	 *
	 * @param id a name
	 * @return the handle, or null when there is none
	 */
	public PSSActionInst takeBoundHandle(String id) {
		return m_early_handles == null ? null : m_early_handles.remove(id);
	}

	/**
	 * Returns the instance at path below this action, through its sub-action handles
	 * (see subHandle).
	 *
	 * @param path a path of names separated by '.'
	 * @return the instance, or null when an element is not found
	 */
	public PSSInst boundPathInst(String path) {
		String[] tokens = path.split("\\.");
		PSSActionInst action = this;
		for (int i = 0; i < tokens.length - 1; i++) {
			action = action.subHandle(tokens[i]);
			if (action == null)
				return null;
		}
		return action.findChild(tokens[tokens.length - 1]);
	}

	/**
	 * Records that a bind statement names ref, the flow object reference at path below
	 * this action, so that a later traversal of this handle, or of a sub-action handle on
	 * the path, which is a new instance (recordTraversal), refers to its object too. A
	 * reference of the sub-action that holds it is copied by copyFlowBindings.
	 *
	 * @param path a path through at least one sub-action handle
	 * @param ref  the reference at path
	 */
	public void recordBoundPath(String path, PSSFlowRefInst ref) {
		PSSActionInst action = this;
		for (String rest = path; rest.indexOf('.') >= 0; rest = rest.substring(rest.indexOf('.') + 1)) {
			if (action.m_handle.m_bound_paths == null)
				action.m_handle.m_bound_paths = new LinkedHashMap<String, PSSFlowRefInst>();
			action.m_handle.m_bound_paths.putIfAbsent(rest, ref);
			action = action.subHandle(rest.substring(0, rest.indexOf('.')));
			if (action == null)
				return;
		}
	}

	/**
	 * Binds each flow object reference below the sub-action handles of this new traversal
	 * instance that a bind statement names (recordBoundPath) to the object of the same
	 * reference of another traversal of the handle.
	 */
	private void copyBoundPaths() {
		if (m_handle.m_bound_paths == null)
			return;
		for (Map.Entry<String, PSSFlowRefInst> e : new ArrayList<Map.Entry<String, PSSFlowRefInst>>(
				m_handle.m_bound_paths.entrySet())) {
			PSSFlowRefInst theirs = e.getValue();
			PSSInst mine = boundPathInst(e.getKey());
			if (!theirs.isBound() || !(mine instanceof PSSFlowRefInst) || ((PSSFlowRefInst) mine).isBound())
				continue;
			PSSFlowRefInst r = (PSSFlowRefInst) mine;
			r.bind(theirs.getVar());
			r.setBindSource(theirs.getBindWhere(), theirs.getBindText());
			if (theirs.isNamedByBind())
				r.setNamedByBind();
			recordBoundPath(e.getKey(), r);
		}
	}

	/**
	 * Gives this handle field instance the initializer list of its declaration, which
	 * every traversal of the handle applies.
	 *
	 * @param init the list, or null
	 */
	public void setDeclInitializers(List<PSSActionInitializer> init) {
		m_decl_init = init;
	}

	/**
	 * Gives this instance the initializer list of the traversal statement that traverses
	 * it.
	 *
	 * @param init the list, or null
	 */
	public void setTraversalInitializers(List<PSSActionInitializer> init) {
		m_trav_init = init;
	}

	/**
	 * Whether the solve of this traversal runs no code that may write a value outside
	 * it: its type is inert (PSSActionModel.solveIsInert), and no in-line constraint,
	 * in-line default, member constraint of the holder on its comp (PSSHandleComp) or
	 * initializer of the handle declaration or of the traversal statement, either side
	 * of it with the indexes of its target, calls a function or a method.
	 *
	 * @return whether its solve leaves every other value as it is
	 */
	public boolean solveIsInert() {
		if (!((PSSActionModel) getTypeDecl()).solveIsInert() || !m_c_list.callFree() || !m_def_c_list.callFree()
				|| !pssgen.solver.PSSHandleComp.callFree(this))
			return false;
		for (List<PSSActionInitializer> list : Arrays.asList(m_handle.m_decl_init, m_trav_init)) {
			if (list == null)
				continue;
			for (PSSActionInitializer i : list) {
				if (pssgen.expr.PSSPathReads.paths(i.getLhs()) == null
						|| i.getRhs() != null && pssgen.expr.PSSPathReads.paths(i.getRhs()) == null)
					return false;
			}
		}
		return true;
	}

	/**
	 * Applies the initializer lists of this traversal before pre_solve: those of the
	 * handle declaration, then those of the traversal statement (PSS 3.1 Section 11.3.1.1
	 * b) i) and ii)). A declaration is in the body of the action that declares the handle,
	 * so the names of its list resolve there, not in the scope of the activity statement
	 * that traverses the handle (Section 18.3 b)).
	 */
	public void applyInitializers() {
		List<PSSActionInitializer> decl = m_handle.m_decl_init;
		if (decl != null) {
			PSSInst scope = m_traversal_scope;
			m_traversal_scope = null;
			try {
				for (PSSActionInitializer i : decl)
					i.apply(this);
			} finally {
				m_traversal_scope = scope;
			}
		}
		if (m_trav_init != null)
			for (PSSActionInitializer i : m_trav_init)
				i.apply(this);
	}

	/**
	 * Records the scope of the activity statement that traverses this instance: the
	 * traversing action, or an instance under it that holds the index of a repeat or the
	 * iterator of a foreach around the traversal. The instance of a named handle is a
	 * child of the action and not of that scope, and PSS 3.1 Section 13.1.4 evaluates
	 * the paths of an in-line constraint that name no field of the sub-action in the
	 * context of the containing action, where the index is visible (Section 11.4.1.1 b)).
	 *
	 * @param scope the instance the traversal statement is evaluated in
	 */
	public void setTraversalScope(PSSInst scope) {
		m_traversal_scope = scope;
	}

	/**
	 * The instance at which a name that this action does not declare is looked up next:
	 * the scope of the activity statement that traverses this instance, or the parent
	 * when no scope is recorded.
	 *
	 * @return the scope, or the parent
	 */
	public PSSInst traversalScope() {
		return m_traversal_scope != null ? m_traversal_scope : getParent();
	}

	/**
	 * The instance a traversal of this action handle records. PSS 3.1 Section 11.3.1.1 a):
	 * the handle is randomized and evaluated where each traversal occurs, and Section
	 * 13.1.4: the in-line constraints of a traversal apply to that traversal only. The
	 * first traversal records this instance; a later one records a new instance of the
	 * same type, which takes the place of this one in the parent and keeps the flow
	 * object bindings of the handle.
	 *
	 * @return the instance to record
	 */
	public PSSActionInst recordTraversal() {
		if (m_handle.m_traversals == null) {
			m_handle.m_traversals = new ArrayList<PSSActionInst>();
		}
		if (!m_recorded) {
			m_recorded = true;
			m_handle.m_traversals.add(this);
			return this;
		}
		PSSActionInst fresh = (PSSActionInst) getTypeDecl().declInst(getId(), false);
		fresh.m_recorded = true;
		fresh.m_handle = m_handle;
		fresh.copyFlowBindings(this);
		fresh.copyBoundPaths();
		getParent().replaceInst(this, fresh);
		m_handle.m_current = fresh;
		m_handle.m_traversals.add(fresh);
		return fresh;
	}

	/**
	 * Tells whether other is this instance or another traversal of the same action
	 * handle: PSS 3.1 Section 11.3.1.1 a) randomizes the handle at each traversal, and a
	 * bind statement names the handle, so its traversals share each flow object.
	 *
	 * @param other an action instance, or null
	 * @return whether both are traversals of one handle
	 */
	public boolean isTraversalOfSameHandle(PSSActionInst other) {
		return other != null && m_handle == other.m_handle;
	}

	/**
	 * Tells whether other is a traversal of the same action handle as this instance, or
	 * the same sub-action handle of traversals of one action handle: a bind statement
	 * that names a reference through a compound action's handle names each of its
	 * traversals (see recordBoundPath), and each traversal outputs the object again.
	 *
	 * @param other an action instance, or null
	 * @return whether both are traversals of one handle, at any depth
	 */
	public boolean isSameHandlePath(PSSActionInst other) {
		if (isTraversalOfSameHandle(other))
			return true;
		if (other == null || !getId().equals(other.getId()))
			return false;
		PSSInst mine = getParent();
		PSSInst theirs = other.getParent();
		return mine != theirs && mine instanceof PSSActionInst && theirs instanceof PSSActionInst
			&& ((PSSActionInst) mine).isSameHandlePath((PSSActionInst) theirs);
	}

	/**
	 * Returns the instances the traversals of this action's handle have recorded, in
	 * order, or this instance alone when no traversal has recorded one.
	 *
	 * @return the traversal instances of the handle
	 */
	public List<PSSActionInst> getTraversals() {
		List<PSSActionInst> t = m_handle.m_traversals;
		return t != null ? t : Collections.singletonList(this);
	}

	/**
	 * Binds each flow object reference of this instance to what the same reference of
	 * another traversal instance of the handle is bound to, unless that object belongs to
	 * the other traversal alone (see PSSStructInst.isOfTraversal): a bind statement names
	 * the handle, an equality constraint of the action's own references one traversal.
	 *
	 * @param from a traversal instance of the same handle
	 */
	private void copyFlowBindings(PSSActionInst from) {
		for (PSSInst ref : from.getInsts()) {
			if (ref instanceof PSSFlowRefInst && ((PSSFlowRefInst) ref).isBound()) {
				PSSFlowRefInst theirs = (PSSFlowRefInst) ref;
				if (theirs.getVar() instanceof PSSStructInst && ((PSSStructInst) theirs.getVar()).isOfTraversal())
					continue;
				PSSInst mine = findChild(ref.getId());
				if (mine instanceof PSSFlowRefInst) {
					((PSSFlowRefInst) mine).bind(theirs.getVar());
					((PSSFlowRefInst) mine).setBindSource(theirs.getBindWhere(), theirs.getBindText());
					if (theirs.isNamedByBind())
						((PSSFlowRefInst) mine).setNamedByBind();
				}
			}
		}
	}

	/**
	 * Puts this traversal instance of a handle in the handle's place before it is
	 * traversed, so that a reference to the handle reads the most recently selected
	 * values (PSS 3.1 Section 13.1.4).
	 */
	public void takeHandlePlace() {
		PSSActionInst cur = m_handle.m_current;
		if (cur != this) {
			getParent().replaceInst(cur, this);
			m_handle.m_current = this;
		}
	}

	/** for a handle field instance: the instance of its traversals traversed last */
	private PSSActionInst m_solved;

	/**
	 * Returns the handle field instance this instance is a traversal of.
	 *
	 * @return the handle field instance, or {@code null} when no traversal of a handle
	 *         recorded this instance (an anonymous or an inferred traversal)
	 */
	public PSSActionInst getTraversedHandle() {
		return m_handle.m_traversals != null ? m_handle : null;
	}

	/**
	 * Puts this traversal instance of a handle in the handle's place to traverse it, and
	 * keeps it as the traversal that the sub-actions traversed after it read.
	 */
	public void takeHandlePlaceToTraverse() {
		takeHandlePlace();
		m_handle.m_solved = this;
	}

	/**
	 * For a handle field instance: puts the traversal instance traversed last in the
	 * handle's place, where the sub-actions traversed next read the handle.
	 */
	public void takeSolvedPlace() {
		if (m_solved != null)
			m_solved.takeHandlePlace();
	}

	/**
	 * For a handle field instance: puts the traversal instance recorded last in the
	 * handle's place, where the activity statements after that traversal read the handle.
	 */
	public void takeRecordedPlace() {
		if (m_traversals != null)
			m_traversals.get(m_traversals.size() - 1).takeHandlePlace();
	}
}
