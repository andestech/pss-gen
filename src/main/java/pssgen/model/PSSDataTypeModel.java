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
	 * the lexical scope the type name is written in, which tells the imports it sees
	 * (PSS 3.1 Section 18.1.3); null to take that of m_location
	 */
	private final transient PSSLexicalScope m_lexical;

	/**
	 * Constructs this data type, whose name is written in the lexical scope of loc.
	 *
	 * @param loc  a model where this data type appears, not necessary the parent
	 * @param type the name of the data type to be resolved later
	 */
	public PSSDataTypeModel(PSSModel loc, String type) {
		this(loc, type, null);
	}

	/**
	 * Constructs this data type.
	 *
	 * @param loc  a model where this data type appears, not necessary the parent
	 * @param type the name of the data type to be resolved later
	 * @param lex  the lexical scope the name is written in; null to take that of loc
	 */
	public PSSDataTypeModel(PSSModel loc, String type, PSSLexicalScope lex) {
		super("");
		m_location = loc;
		m_type = type;
		m_lexical = lex;
	}

	/**
	 * Resolve the data type.
	 *
	 * @return the data type denoted by this one
	 */
	public PSSModel resolve() {
		PSSModel type = m_lexical != null ? m_location.findDeclaration(m_type, m_lexical)
			: m_location.findDeclaration(m_type);
		// The visitor reports an annotation type with the location of its name once all
		// input files are read; this stops a resolution on a path without that check.
		if (type instanceof PSSAnnotationModel)
			PSSMessage.Error("PSS 3.1 Section 7.13", PSSAnnotationModel.notADataType(m_type));
		return type;
	}

	/**
	 * The declaration this type names; an error when it names none (PSS 3.1 Section
	 * 18.3).
	 *
	 * @return the declaration
	 */
	public PSSModel declared() {
		PSSModel type = resolve();
		if (type == null)
			PSSMessage.Error("PSS 3.1 Section 18.3", notDeclared());
		return type;
	}

	@Override
	public boolean isCompatible(PSSModel m) {
		return declared().isCompatible(m);
	}

	@Override
	public PSSInst declInst(String id, boolean rand) {
		return declInst(id, rand, null);
	}

	@Override
	public PSSInst declInst(String id, boolean rand, PSSRun run) {
		return declared().declInst(id, rand, run);
	}

	/**
	 * The text of the error for this type name when it names no declaration (see
	 * {@link PSSModel#typeNotDeclared}).
	 *
	 * @return the text, without the location
	 */
	public String notDeclared() {
		return m_location.typeNotDeclared(m_type, m_lexical);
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
