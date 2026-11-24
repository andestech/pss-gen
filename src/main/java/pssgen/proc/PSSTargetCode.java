package pssgen.proc;

import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import pssgen.expr.PSSRefPathExpression;
import pssgen.expr.PSSRefPathParser;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSEnumItemInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;

public class PSSTargetCode extends PSSModel {

	/**
	 * The text of a mustache that PSSGen expands, group 1 without the white space around
	 * it: the reference text, which starts as a reference path does, with an identifier
	 * or '::', and goes on with word characters, '.', '::', '[', ']' and '()' with no
	 * white space between them; the template's reference parser resolves it. It covers a
	 * path qualified with '::', e.g. {{e_t::A}}, one that indexes an element with an
	 * identifier or a number, e.g. {{a[1]}}, and a call with no arguments, e.g.
	 * {{s.size()}} (PSS 3.1 Sections 4.7.1.1 and 20.5.3). A template with any other
	 * mustache text, such as the C initializer {{ 0 }}, is reported before it is built
	 * (PSSUnsupportedScan).
	 */
	public static final Pattern REFERENCE = Pattern.compile(
			"\\s*((?:::)?[A-Za-z_](?:[\\w\\.\\[\\]]|::|\\(\\))*)\\s*");

	/**
	 * A mustache whose text is a reference. A reference holds no brace, so in a run of
	 * braces the match starts at the last '{{': {{{x}}} is '{', {{x}} and '}'.
	 */
	private static final Pattern MUSTACHE = Pattern.compile("\\{\\{" + REFERENCE.pattern() + "\\}\\}");

	PSSModel m_root;
	PSSExecKind m_exec_kind;
	String m_language;
	String m_code;
	/** parses the {{...}} references of the code when it is expanded */
	private final PSSRefPathParser m_ref_parser;

	public PSSTargetCode (PSSModel root, PSSExecKind exec_kind, String language, String code, PSSRefPathParser ref_parser) {
		super("");
		m_root = root;
		m_ref_parser = ref_parser;
		m_exec_kind = exec_kind;
		m_language = language;
		m_code = code;
	}

	public void execute_kind (PSSInst inst, PSSExecKind exec_kind) {
		if (exec_kind.equals(m_exec_kind)) {
			execute(inst);
		}
	}

	private void execute(PSSInst inst) {
		// The mustaches, and the functions they call, are evaluated in this target exec
		// block, which shall not modify a mutable component field (PSS 3.1 Section 9.1.6).
		String result;
		inst.run().enterTargetTemplate();
		try {
			result = expand(inst);
		} finally {
			inst.run().leaveTargetTemplate();
		}

		if (result.length() > 0) {
			inst.run().test().println(result);
		}

	}

	/** The code with each mustache replaced by the text of its reference, evaluated in inst. */
	private String expand(PSSInst inst) {
		int begin = 0;
		String residual = m_code;

		String result = "";

		while (residual.length() != 0) {
			Matcher m = MUSTACHE.matcher(residual);
			if (m.find()) {
				int start = m.start();
				int end = m.end();

				String prefix = residual.substring(0, start);
				String ref = m.group(1);

				PSSRefPathExpression ref_exp = m_ref_parser.fromString(m_root, ref, inst.run().log());

				PSSInst var = ref_exp.getInst(inst);

				if (var == null) {
					PSSMessage.Error("EXEC-0001", "Cannot find variable '" + ref + "'");
				}



				result = result.concat(prefix);
				result = result.concat(toTargetCode(var));
				residual = residual.substring(end);
			}
			else {
				result = result.concat(residual);
				residual= "";
			}
		}
		return result;
	}


	public void dump (String indent) {
		System.out.println(indent + "exec body " + m_language + " = \"\"\"");
		System.out.println(indent + "\t" + m_code);
		System.out.println(indent + "\"\"\";");
	}

	/**
	 * The text of a {@code {{...}}} reference. PSS 3.1 Section 4.7.1.1 and Example 306
	 * (Section 20.5.3) print an enum value as the name of its item, for an enum field and
	 * for an item named directly; ASM templates print the item's value, which the
	 * generated assembly uses.
	 */
	private String toTargetCode(PSSInst var) {
		boolean whole = var instanceof PSSIntInst && !((PSSIntInst) var).isAccessBitSelect();
		String text = var.toTargetCode();
		if (whole && !"ASM".equals(m_language)) {
			String name = var instanceof PSSEnumInst ? ((PSSEnumInst) var).getItemName()
					: var instanceof PSSEnumItemInst ? var.getId() : null;
			if (name != null)
				return name;
		}
		return text;
	}
}
