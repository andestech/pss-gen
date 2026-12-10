package pssgen.model;

import java.util.*;

import pssgen.activity.PSSActivity;
import pssgen.activity.PSSFlowObjects;
import pssgen.activity.PSSFlowEquality;
import pssgen.activity.PSSTraversalList;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.proc.PSSExecBlock;
import pssgen.proc.PSSTargetCode;
import pssgen.proc.PSSTargetCodeList;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.solver.PSSFlowConsumers;
import pssgen.solver.PSSFlowDefaults;
import pssgen.solver.PSSHandleComp;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSException;
import pssgen.util.PSSLog;
import pssgen.util.PSSMessage;

public class PSSActionModel extends PSSModel {

	private ArrayList<PSSFlowRefModel> m_flowref;
	private ArrayList<PSSAttrField> m_attrfield;
	private ArrayList<PSSActivity> m_activity;
	private PSSConstraintList m_constraint;
	private PSSConstraintList m_default_constraint;
	private ArrayList<PSSExecBlock> m_exec_list;
	private PSSTargetCodeList m_target_code;
	/**
	 * The labels in the activities, at every nesting level, each mapped to true when it
	 * labels a 'do' traversal and names its action handle (PSS 3.1 Section 11.3.1.1 c)),
	 * and to false when it names a sub-activity, through which a path reaches the action
	 * handles declared in it (11.8.3). PSSGen implements neither reference; the labels
	 * serve a message only and are not part of the model.
	 */
	private transient Map<String, Boolean> m_labels = Collections.emptyMap();

	public PSSActionModel(String id) {
		super(id);
		m_activity  = new ArrayList<PSSActivity>();
		m_flowref   = new ArrayList<PSSFlowRefModel>();
		m_attrfield = new ArrayList<PSSAttrField>();
		m_constraint = new PSSConstraintList();
		m_default_constraint = new PSSConstraintList();
		m_exec_list = new ArrayList<PSSExecBlock>();
		m_target_code = new PSSTargetCodeList();
	}

	@Override
	public PSSActionInst declInst(boolean rand) {
		return (PSSActionInst) super.declInst(rand);
	}

	public PSSActionInst declInst(String id, boolean rand) {
		PSSActionInst inst = new PSSActionInst(id, getId(), this);
		for (int i=0; i<m_flowref.size(); i++) {
			PSSFlowRefModel node = m_flowref.get(i);

			PSSModel type_model = findDeclaration(node.getType());
			if (type_model == null) {
				PSSMessage.Error("PSS 3.1 Section 18.3", node.getWhere() + typeNotDeclared(node.getType(), null));
			}

			// Declare Reference Inst
			PSSFlowRefInst flowref = node.declInst(inst, type_model);
		}

		return inst;
	}

	/**
	 * Sets the labels in the activities of this action.
	 *
	 * @param labels the labels, at every nesting level, each mapped to true for a 'do'
	 *               traversal and to false for a named sub-activity
	 */
	public void setActivityLabels(Map<String, Boolean> labels) {
		m_labels = labels;
	}

	/**
	 * Tells whether id is a label in the activities of this action, at any nesting level,
	 * and what it labels.
	 *
	 * @param id a name
	 * @return true for the label of a 'do' traversal, false for the label of a named
	 *         sub-activity, null when id is no label
	 */
	public Boolean activityLabel(String id) {
		return m_labels.get(id);
	}

	public void addActivityStmt (PSSActivity node) {
		m_activity.add(node);
		node.setParent(this);
	}
	public PSSFlowRefModel addFlowRef (PSSFlowRefModel node) {
		m_flowref.add(node);
		node.setParent(this);
		return node;
	}
	public PSSAttrField addAttrField (PSSAttrField node) {
		m_attrfield.add(node);
		node.setParent(this);
		return node;
	}
	public PSSConstraint addConstraint(PSSConstraint node) {
		m_constraint.add(node);
		node.setParent(this);
		return node;
	}

	public PSSConstraint addDefaultConstraint (PSSConstraint node) {
		m_default_constraint.add(node);
		node.setParent(this);
		return node;
	}

	public PSSTargetCode addTargetCode (PSSTargetCode node) {
		m_target_code.add(node);
		return node;
	}
	public void addExecBlock (PSSExecBlock block) {
		PSSExecKind kind = block.getKind();
		if (kind.equals(PSSExecKind.header) || kind.equals(PSSExecKind.declaration) || kind.equals(PSSExecKind.body)) {
		}
		else if (kind.equals(PSSExecKind.pre_solve) || kind.equals(PSSExecKind.post_solve)) {
			;
		}
		else if (kind.equals(PSSExecKind.init_up) || kind.equals(PSSExecKind.init_down)) {
			PSSMessage.Error("ACTION", kind + " is only valid in component");
		}
		m_exec_list.add(block);
		block.setParent(this);
	}

	private Integer evalAttrField(PSSInst inst) {
		for (int i=0; i<m_attrfield.size(); i++) {
			PSSAttrField attrfield = m_attrfield.get(i);
			attrfield.eval(inst);
		}
		return 0;
	}

	public void evalPreSolve(PSSInst inst) {
		if (m_exec_list.size() > 0) inst.run().log().Info("pre_solve action '" + inst.getType()+ "'");
		for (int i = 0; i < m_exec_list.size(); i++) {
			PSSExecBlock block = m_exec_list.get(i);
			if (block.getKind().equals(PSSExecKind.pre_solve)) {
				inst.run().enterPreSolve();
				try {
					block.eval(inst);
				} finally {
					inst.run().leavePreSolve();
				}
			}
		}
	}

	public void evalPostSolve(PSSInst inst) {
		if (m_exec_list.size() > 0) inst.run().log().Info("post_solve action '" + inst.getType()+ "'");
		for (int i = 0; i < m_exec_list.size(); i++) {
			PSSExecBlock block = m_exec_list.get(i);
			if (block.getKind().equals(PSSExecKind.post_solve)) {
				block.eval(inst);
			}
		}
	}

	public void evalActivity(PSSInst inst) {
		for (int i=0; i<m_activity.size(); i++) {
			PSSActivity item = m_activity.get(i);

			item.evalActivity(inst);

		}
	}

	public  PSSSolver createSolver(PSSInst inst)
	{
		PSSSolver solver = new PSSSolver(inst);

		// constraint declaration; an equality between flow object references binds them
		// instead (PSSFlowEquality), and a constraint on the comp of a sub-action handle
		// binds at the traversal of the handle (PSSHandleComp)
		solver.add(inst, memberConstraints((PSSActionInst) inst));
		solver.addDefaultConstraint(inst, m_default_constraint);
		// inline constraint
		solver.add(inst, PSSFlowEquality.withoutApplied((PSSActionInst) inst, inst.getConstraintList(), false));
		solver.addDefaultConstraint(inst, ((PSSActionInst) inst).getDefaultConstraintList());
		// PSS 3.1 Section 13.4.3: the constraints of the actions solved before on the flow
		// objects that this solve randomizes hold on the values it gives them
		PSSFlowConsumers.of(inst.run()).addTo(solver, (PSSActionInst) inst);
		// PSS 3.1 Section 13.4.8: the member constraints of the holder on the comp of the
		// handle that inst is a traversal of
		PSSHandleComp.addTo(solver, (PSSActionInst) inst);

		return solver;
	}

	/** The member constraints of the type of inst that its own solve takes. */
	private PSSConstraintList memberConstraints(PSSActionInst inst) {
		return PSSHandleComp.withoutDeferred(inst, PSSFlowEquality.withoutApplied(inst, m_constraint, true));
	}


	/**
	 * Solves the fields of inst with its component context fixed (PSS 3.1 Section
	 * 13.4.5): with comp fixed, a reference to it is a constant in the solve. When no
	 * solution exists, or the solve stops with an error, an input of inst that reads a
	 * reused output is decided again (see PSSTraversalList.retryInput), and the draws
	 * start again from where that solve started; when none does,
	 * the next candidate becomes the context (see PSSComponentRefInst.abandon) after a
	 * solve with no solution, and the error ends the run. The solve then starts again
	 * from the state before the first one, with a new solver; pre_solve is not evaluated
	 * again.
	 *
	 * @return the number of draws of the solve that succeeded
	 */
	private int solve(PSSActionInst inst, PSSSolver solver) {
		String mode = inst.run().options().solver();
		inst.comp().beginSolve();
		for (;;) {
			long drawn = inst.run().random().state();
			// rand lists take part with the size pre_solve left them (PSS 3.1 Section 7.9.3.4)
			solver.expandRandomLists();
			PSSFlowConsumers flow = PSSFlowConsumers.of(inst.run());
			PSSFlowConsumers.Held held = flow.hold(inst);
			try {
				inst.comp().keepFeasible(solver);
				try {
					return mode.equals("propagate") ? solver.solvePropagate()
						: mode.equals("uniform") ? solver.solveUniform() : solver.solveRetryThenPropagate();
				} catch (PSSException e) {
					// an error that is not a failure of the solve ends the run, unless an
					// input reads a reused output: the solve is then tried without it
					boolean gives_up = PSSSolver.givesUp(e);
					PSSException failure = gives_up ? solver.withFlowDefaults(solver.noValues(e, inst)) : e;
					// a PSS-ERROR may come from a constraint that another action declares
					if (gives_up || failure.getID() != null)
						failure = flow.withConstraints(failure, inst);
					solver.restoreSavedDomains();
					if (!PSSTraversalList.retryInput(inst, failure, drawn) && !(gives_up && inst.comp().abandon(failure)))
						throw failure;
				}
			} finally {
				held.release();
				solver.releaseRandomLists();
			}
			solver = createSolver(inst);
			inst.collectConstraint(solver);
		}
	}

	public Integer traverse(PSSActionInst inst) {
		if (inst.isTraversed()) {
			return 0;
		}
		inst.setTraversed();

		PSSLog log = inst.run().log();
		log.Info("traverse action '" + inst.getType()+ "'");
		inst.rejectUnsupportedRefs();

		// PSS 3.1 Section 11.3.1.1 f): the component context is chosen when the action is
		// traversed. It is chosen first, so the field initializers and pre_solve read the
		// context that the solve keeps when a solution exists with it (see solve()).
		inst.chooseContext();

		evalAttrField(inst);
		inst.setInitialized(true);

		// PSS 3.1 Section 11.3.1.1 b): the initializer lists of the handle declaration and
		// of the traversal statement are applied before pre_solve and the solve; they
		// override the field initializers.
		inst.applyInitializers();

		// Create solver; it reads the sub-action handles, which evalAttrField makes, to
		// tell an equality between their references (PSSFlowEquality)
		PSSSolver solver = createSolver(inst);

		inst.collectConstraint(solver);

		// pre_solve
		evalPreSolve(inst);

		// PSS 3.1 Section 13.1.11 h): the solve applies the defaults of every reference
		// to the flow objects of inst, which hold together only when they agree
		PSSFlowDefaults.checkReferences(inst);

		// solve
		log.Info("solve action '" + inst.getType()+ "'");
		int interation = solve(inst, solver);
		log.Debug("solve iteration: " + String.valueOf(interation));
		// PSS 3.1 Section 13.4.3: the constraints of inst on its flow objects, those the
		// solver was given, are kept for the later solves of these objects, and those on its
		// inputs are checked on the values of their objects when the scenario is complete
		PSSFlowConsumers.of(inst.run()).solved(inst, memberConstraints(inst),
			PSSFlowEquality.withoutApplied(inst, inst.getConstraintList(), false));

		// post_solve
		evalPostSolve(inst);
		inst.setSolved();
		PSSTraversalList.solved(inst);

		// activity
		evalActivity(inst);
		inst.activityEvaluated();
		// every traversal of the sub-action handles is recorded, so the equalities between
		// their references join the references of each traversal, as a bind does
		PSSFlowEquality.applySub(inst);
		// PSS 3.1 Section 13.1.11 h): every traversal statement of the activity has
		// attached its with block, so the defaults of the references that the bind
		// statements of the activity make refer to one object are final
		PSSFlowDefaults.checkBinds(inst);
		// PSS 3.1 Section 11.10: a bind of a reference of inst itself is an error or not
		// supported; reported after the comparison above, which 13.1.11 h) requires for
		// such a bind too
		inst.reportHierarchicalBind();

		// flow objects for the outputs that no bind statement names
		inst.inferSubAction();

		// traverse sub-actions; the inputs that no bind statement names are decided when
		// their action is reached
		inst.traverseSubAction();

		// its outputs are available to the inputs decided after its traversal
		PSSFlowObjects.of(inst.run()).completed(inst);

		return 0;
	}

	public void getTargetCode(PSSInst inst, PSSExecKind exec_kind) {
		m_target_code.execute_kind(inst, exec_kind);
	}

	/**
	 * The first flow object reference of this action of the given direction whose type,
	 * resolved in the scope of this action, is flow_data_type. A type is compared as a
	 * declaration, not by its name: the reference may name it qualified, and two types of
	 * one name may be declared in different scopes.
	 */
	public PSSFlowRefModel getFlowRef(boolean output, PSSModel flow_data_type) {
		for (int i=0; i<m_flowref.size(); i++) {
			PSSFlowRefModel node = m_flowref.get(i);
			if (node.isOutput() == output && findDeclaration(node.getType()) == flow_data_type) {
				return node;
			}
		}
		return null;
	}

	public void dump_activity (String indent) {
		if (m_activity.size() == 0)
			return;
		System.out.println(indent + "activity {");
		for (int i=0; i<m_activity.size(); i++) {
			PSSActivity item = m_activity.get(i);
			item.dump(indent + "\t");
		}
		System.out.println(indent + "}");
	}
	public void dump_attrfield (String indent) {
		for (int i=0; i<m_attrfield.size(); i++) {
			PSSModel node = m_attrfield.get(i);
			node.dump(indent);
		}
	}
	public void dump_constraint(String indent) {
		for (int i=0; i<m_constraint.size(); i++) {
			System.out.println(indent + "constraint ");
			PSSConstraint c = m_constraint.get(i);
			c.dump(indent + "\t");
		}
	}
	public void dump (String indent) {

		System.out.println(indent + "action " +  getId() + " {");

		for (int i=0; i<m_flowref.size(); i++) {
			PSSModel node = m_flowref.get(i);
			node.dump(indent + "\t");
		}

		dump_attrfield(indent + "\t");
		dump_constraint(indent + "\t");

		for (int i=0; i<m_exec_list.size(); i++) {
			PSSExecBlock block = m_exec_list.get(i);
			block.dump(indent + "\t");
		}

		dump_activity(indent + "\t");

		m_target_code.dump(indent + "\t");

		System.out.println(indent + "}");
	}

	/** @return true when this action type declares an input flow object reference */
	public boolean hasInput() {
		for (PSSFlowRefModel ref : m_flowref) {
			if (!ref.isOutput())
				return true;
		}
		return false;
	}

	/** An action instance holds its fields once it is traversed, its flow object references from the start. */
	@Override
	public boolean declaresField(String id) {
		for (PSSAttrField field : m_attrfield) {
			if (field.m_data_decl.declares(id))
				return true;
		}
		for (PSSFlowRefModel ref : m_flowref) {
			if (ref.getId().equals(id))
				return true;
		}
		return false;
	}

	/**
	 * A new instance of the action handle field id of this action, as the traversal of an
	 * instance of this action makes it (evalAttrField), without its initializer list.
	 *
	 * @param holder the instance of this action that holds the field
	 * @param id     a name
	 * @return the instance, or null when id is no action handle field declared without
	 *         dimensions
	 */
	public PSSActionInst newHandle(PSSInst holder, String id) {
		if (!declaresActionHandle(id))
			return null;
		for (PSSAttrField field : m_attrfield) {
			if (field.m_data_decl.declares(id)) {
				PSSInst inst = field.newFieldInst(holder, id);
				return inst instanceof PSSActionInst ? (PSSActionInst) inst : null;
			}
		}
		return null;
	}

	/**
	 * Tells whether id is a field of this action whose type is an action type, a named
	 * action handle. It resolves the type of the field, so it is called once every
	 * declaration of the model is known.
	 *
	 * @param id a name
	 * @return true when id is a field, or an array field, of an action type
	 */
	public boolean declaresActionHandle(String id) {
		for (PSSAttrField field : m_attrfield) {
			if (field.m_data_decl.declares(id)) {
				PSSModel type = field.m_data_decl.getType();
				if (type instanceof PSSDataTypeModel)
					type = ((PSSDataTypeModel) type).resolve();
				return type instanceof PSSActionModel;
			}
		}
		return false;
	}

	/**
	 * A data field, whose type is as written (see PSSModel.fieldType); then a flow
	 * object reference, whose type is the declaration of the flow object type it names,
	 * found by name; then the built-in field comp, whose type is the component type of
	 * this action (PSS 3.1 Section 9.1.5).
	 */
	@Override
	public PSSModel fieldType(String id) {
		for (PSSAttrField field : m_attrfield) {
			PSSModel t = field.m_data_decl.fieldType(id);
			if (t != null)
				return t;
		}
		for (PSSFlowRefModel ref : m_flowref) {
			if (ref.getId().equals(id))
				return findDeclaration(ref.getType());
		}
		if (id.equals("comp") && getParent() instanceof PSSComponentModel)
			return getParent();
		return null;
	}

	public final ArrayList<PSSFlowRefModel> getFlowref() {
		return m_flowref;
	}

	public final ArrayList<PSSAttrField> getAttrfield() {
		return m_attrfield;
	}

	public final ArrayList<PSSActivity> getActivity() {
		return m_activity;
	}

	public final PSSConstraintList getConstraint() {
		return m_constraint;
	}

	public final PSSConstraintList getDefaultConstraint() {
		return m_default_constraint;
	}

	public final ArrayList<PSSExecBlock> getExecList() {
		return m_exec_list;
	}

	public final PSSTargetCodeList getTargetCode() {
		return m_target_code;
	}

	/** solveIsInert(), once computed; null before */
	private transient Boolean m_inert;

	/**
	 * Whether a traversal of this type runs no code that may write a value outside its
	 * own instance: the action is atomic, has no pre_solve or post_solve exec block, and
	 * calls no function in its constraints, defaults and field initializers, nor in those
	 * of the struct and flow object types it holds (see PSSSolveEffects).
	 *
	 * @return whether its solve leaves every other value as it is
	 */
	public boolean solveIsInert() {
		if (m_inert == null)
			m_inert = PSSSolveEffects.inert(this, m_activity, m_exec_list, m_attrfield, m_flowref, m_constraint,
					m_default_constraint);
		return m_inert;
	}
}
