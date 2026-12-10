package pssgen.model;

import java.util.*;
import java.util.stream.Collectors;

import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSStructInst;
import pssgen.proc.PSSExecBlock;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.util.PSSMessage;

public class PSSStructModel extends PSSModel implements PSSIAggregate {

	PSSStructKind m_struct_kind;
	private ArrayList<PSSAttrField> m_attrfield;
	private PSSConstraintList m_constraint;
	private PSSConstraintList m_default_constraint;

	public PSSStructModel(PSSStructKind struct_kind, String id) {
		super(id);
		m_struct_kind = struct_kind;
		m_attrfield = new ArrayList<PSSAttrField>();
		m_constraint = new PSSConstraintList();
		m_default_constraint = new PSSConstraintList();
	}

	@Override
	public boolean isCompatible(PSSModel model) {
		if (model instanceof PSSDataTypeModel)
			model = ((PSSDataTypeModel) model).declared();

		return getHierarchyId() == model.getHierarchyId();
	}

	/**
	 * Returns the struct kind of this struct.
	 *
	 * @return the struct kind of this struct
	 */
	public PSSStructKind getStructKind() {
		return m_struct_kind;
	}

	public PSSAttrField addAttrField(PSSAttrField node) {
		m_attrfield.add(node);
		node.setParent(this);
		return node;
	}

	public PSSConstraint addConstraint(PSSConstraint node) {
		m_constraint.add(node);
		node.setParent(this);
		return node;
	}

	public PSSConstraint addDefaultConstraint(PSSConstraint node) {
		m_default_constraint.add(node);
		node.setParent(this);
		return node;
	}

	/**
	 * Rejects an exec block of a kind that PSS 3.1 Section 20.1.2 does not allow in a
	 * struct or flow/resource object type: body, valid only in action types, and
	 * init_down and init_up, valid only in component types. The kinds the section allows
	 * here are reported before the model is built, so no exec block is kept.
	 */
	@Override
	public void addExecBlock(PSSExecBlock block) {
		PSSExecKind kind = block.getKind();
		if (kind.equals(PSSExecKind.body))
			PSSMessage.Error("ACTION", kind + " is only valid in action");
		else if (kind.equals(PSSExecKind.init_up) || kind.equals(PSSExecKind.init_down))
			PSSMessage.Error("ACTION", kind + " is only valid in component");
		super.addExecBlock(block);
	}

	public PSSConstraintList getConstraintList() {
		return m_constraint;
	}

	public PSSStructInst declInst(String id, boolean rand) {
		PSSStructInst struct_var = new PSSStructInst(id, getId(), this, rand);
		for (int i = 0; i < m_attrfield.size(); i++) {
			PSSAttrField attrfield = m_attrfield.get(i);
			attrfield.eval(struct_var);
		}
		return struct_var;
	}

	@Override
	public String getText() {
		return m_struct_kind.toString() + " " + getId() + " { "
				+ String.join(" ", m_attrfield.stream().map(a -> a.getText()).collect(Collectors.toList())) + " }";
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + m_struct_kind.toString() + " " + getId() + " {");

		for (int i = 0; i < m_attrfield.size(); i++) {
			PSSModel node = m_attrfield.get(i);
			node.dump(indent + "\t");
		}
		System.out.println(indent + "}");
	}

	@Override
	public boolean declaresField(String id) {
		for (PSSAttrField field : m_attrfield) {
			if (field.m_data_decl.declares(id))
				return true;
		}
		return false;
	}

	@Override
	public PSSModel fieldType(String id) {
		for (PSSAttrField field : m_attrfield) {
			PSSModel t = field.m_data_decl.fieldType(id);
			if (t != null)
				return t;
		}
		return null;
	}

	public final ArrayList<PSSAttrField> getAttrfield() {
		return m_attrfield;
	}

	public final PSSConstraintList getConstraint() {
		return m_constraint;
	}

	public final PSSConstraintList getDefaultConstraint() {
		return m_default_constraint;
	}
}
