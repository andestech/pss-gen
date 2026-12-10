package pssgen.model;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import pssgen.activity.PSSActivity;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPathReads;
import pssgen.proc.PSSExecBlock;

/**
 * Tells whether the traversal of an atomic action type runs code that may write a value
 * outside the action: a pre_solve or post_solve exec block, which may assign any field it
 * reaches by its path and the mutable fields of components (PSS 3.1 Section 9.1.6), or a
 * function or method call, whose body may do the same. The check is conservative: an
 * expression that PSSPathReads.paths does not walk counts as a call, and so does a field
 * type that is not a plain data type, a struct or a flow or resource object type.
 */
final class PSSSolveEffects {

	private PSSSolveEffects() {
	}

	/**
	 * Whether a traversal of type runs no code that may write outside it: type has no
	 * activity, no pre_solve or post_solve exec block, and no call in its constraints,
	 * default constraints, field initializers and array sizes, nor in those of the struct
	 * and flow object types of its fields and references.
	 */
	static boolean inert(PSSActionModel type, List<PSSActivity> activity, List<PSSExecBlock> execs,
			List<PSSAttrField> fields, List<PSSFlowRefModel> refs, pssgen.solver.PSSConstraintList constraints,
			pssgen.solver.PSSConstraintList defaults) {
		if (!activity.isEmpty())
			return false;
		for (PSSExecBlock b : execs) {
			if (b.getKind().equals(PSSExecKind.pre_solve) || b.getKind().equals(PSSExecKind.post_solve))
				return false;
		}
		Set<PSSModel> seen = Collections.newSetFromMap(new IdentityHashMap<PSSModel, Boolean>());
		if (!constraints.callFree() || !defaults.callFree() || !fieldsInert(fields, seen))
			return false;
		for (PSSFlowRefModel r : refs) {
			PSSModel object = type.findDeclaration(r.getType());
			if (!(object instanceof PSSStructModel) || !structInert((PSSStructModel) object, seen))
				return false;
		}
		return true;
	}

	/** Whether no call is in the constraints and fields of struct, nor of the types they hold. */
	private static boolean structInert(PSSStructModel struct, Set<PSSModel> seen) {
		if (!seen.add(struct))
			return true;
		return struct.getConstraint().callFree() && struct.getDefaultConstraint().callFree()
				&& fieldsInert(struct.getAttrfield(), seen);
	}

	private static boolean fieldsInert(List<PSSAttrField> fields, Set<PSSModel> seen) {
		for (PSSAttrField f : fields) {
			PSSDataDeclModel decl = f.m_data_decl;
			for (PSSDataInstModel d : decl.m_inst_list.m_list) {
				if (!callFree(d.getDimExp()) || !callFree(d.getInitExp()))
					return false;
			}
			if (!typeInert(decl.getType(), seen))
				return false;
		}
		return true;
	}

	private static boolean typeInert(PSSModel type, Set<PSSModel> seen) {
		if (type instanceof PSSFloatTypeModel || type instanceof PSSIntModel || type instanceof PSSBoolModel
				|| type instanceof PSSStringModel || type instanceof PSSEnumModel)
			return true;
		if (type instanceof PSSDataTypeModel)
			return typeInert(((PSSDataTypeModel) type).resolve(), seen);
		if (type instanceof PSSStructModel)
			return structInert((PSSStructModel) type, seen);
		if (type instanceof PSSArrayModel)
			return callFree(((PSSArrayModel) type).m_size_exp)
					&& typeInert(((PSSArrayModel) type).getElementTypeModel(), seen);
		if (type instanceof PSSListModel)
			return typeInert(((PSSListModel) type).getElementTypeModel(), seen);
		if (type instanceof PSSSetModel)
			return typeInert(((PSSSetModel) type).getElementTypeModel(), seen);
		if (type instanceof PSSMapModel)
			return typeInert(((PSSMapModel) type).getKeyType(), seen)
					&& typeInert(((PSSMapModel) type).getValueType(), seen);
		return false;
	}

	/** Whether x is absent or calls nothing. */
	private static boolean callFree(PSSExpression x) {
		return x == null || PSSPathReads.paths(x) != null;
	}
}
