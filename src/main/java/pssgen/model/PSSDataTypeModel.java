package pssgen.model;

import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

/**
 * A {@code PSSDataTypeModel} is a data type with delayed resolution.
 */
public class PSSDataTypeModel extends PSSModel {

	/** a model where this data type is used */
	PSSModel m_location;

	/** the type name to be resolved later */
	String m_type;

	/**
	 * Constructs this data type.
	 *
	 * @param loc  a model where this data type appears, not necessary the parent
	 * @param type the name of the data type to be resolved later
	 */
	public PSSDataTypeModel(PSSModel loc, String type) {
		super("");
		m_location = loc;
		m_type = type;
	}

	/**
	 * Resolve the data type.
	 *
	 * @return the data type denoted by this one
	 */
	public PSSModel resolve() {
		PSSModel type = m_location.findDeclaration(m_type);
		// The visitor reports an annotation type with the location of its name once all
		// input files are read; this stops a resolution on a path without that check.
		if (type instanceof PSSAnnotationModel)
			PSSMessage.Error("PSS 3.1 Section 7.13", PSSAnnotationModel.notADataType(m_type));
		return type;
	}

	@Override
	public boolean isCompatible(PSSModel m) {
		return resolve().isCompatible(m);
	}

	@Override
	public PSSInst declInst(String id, boolean rand) {
		return declInst(id, rand, null);
	}

	@Override
	public PSSInst declInst(String id, boolean rand, PSSRun run) {
		PSSModel type_decl = resolve();
		if (type_decl == null) {
			PSSMessage.Error("DataType", "Cannot find type declaration '" + m_type +
					"'");
		}

		return type_decl.declInst(id, rand, run);
	}

	@Override
	public String getText() {
		return m_type;
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + m_type);
	}

};
