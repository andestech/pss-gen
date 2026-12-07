package pssgen.inst;

import java.util.function.Supplier;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPathReads;
import pssgen.expr.PSSTyped;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSDataInstModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

/**
 * A static constant of a type or package (PSS 3.1 Sections 7.1.1, 18.1.1.1 b)). Its
 * initializer is a constant expression (PSS 3.1 Section 8.2) that may name enum items and
 * other static constants, which exist only once the model is instantiated, and may call
 * pure functions, which run in a run; so the constant takes its value when it is first
 * looked up in a run, once per run.
 * <p>
 * The initializer is evaluated in a scope of its own, which holds no instance of the
 * component tree: a compile-time expression depends only on types and static constants
 * (PSS 3.1 Section 19.1.2), so its value does not depend on where or when it is first
 * read.
 */
public class PSSStaticConstInst extends PSSInst {

	private final PSSModel m_scope;
	private final PSSDataInstModel m_decl;
	private final PSSModel m_data_type;
	/** the lexical scope the declaration is written in, which tells the imports its initializer sees */
	private final transient PSSLexicalScope m_lexical;
	/** the run m_value belongs to */
	private PSSRun m_value_run;
	private PSSInst m_value;
	private boolean m_evaluating;

	/**
	 * Constructs a static constant.
	 *
	 * @param scope     the type or package that declares it
	 * @param decl      its name and initializer
	 * @param data_type its data type
	 * @param lex       the lexical scope the declaration is written in
	 */
	public PSSStaticConstInst(PSSModel scope, PSSDataInstModel decl, PSSModel data_type, PSSLexicalScope lex) {
		super(decl.getId(), "", false);
		m_scope = scope;
		m_decl = decl;
		m_data_type = data_type;
		m_lexical = lex;
	}

	/**
	 * PSS 3.1 Section 18.2 c): a constant is referenced in the initializer of another
	 * constant only after its declaration, in the same source unit or an earlier one.
	 * The body of a function the initializer calls is not the initializer, so a reference
	 * there is not checked (run.constOrder() is -1).
	 */
	private void checkDeclaredBefore(PSSRun run) {
		long outer = run.constOrder();
		long own = run.sourceOrder(m_decl.getWhere());
		if (PSSRun.sameSource(own, outer) && own > outer) {
			String at = m_decl.getWhere();
			PSSMessage.ErrorInConst("PSS 3.1 Section 18.2 c)", "A constant is referenced in the initializer of "
				+ "another constant only after its declaration: '" + run.constText() + "' references " + constName()
				+ ", declared later at " + at.substring(0, at.length() - 2));
		}
	}

	/** @return the type or package that declares this constant */
	public PSSModel scope() {
		return m_scope;
	}

	/** The name messages give the constant: qualified by its type or package, if any. */
	public String constName() {
		String scope = m_scope.getHierarchyId();
		return scope == null || scope.isEmpty() ? m_decl.getId() : scope + "::" + m_decl.getId();
	}

	@Override
	public PSSInst resolveStatic(PSSRun run) {
		if (s_unevaluated > 0)
			return this;
		if (run != null && run.inConstInitializer() && !run.inProbe())
			checkDeclaredBefore(run);
		if (m_value != null && m_value_run == run)
			return m_value;
		PSSPathReads.creating(null);
		String text = m_decl.getText();
		if (m_evaluating) {
			// PSS 3.1 Section 18.2 c): a constant is referenced in the initializer of
			// another constant only after its declaration, so never in its own.
			String chain = run == null ? null : run.constChain(constName());
			PSSMessage.ErrorInConst("PSS 3.1 Section 18.2", "A constant cannot depend on itself: "
				+ (chain != null ? chain : "'" + text + "' -> " + constName()));
		}
		m_evaluating = true;
		if (run != null)
			run.enterConst(constName(), text, run.sourceOrder(m_decl.getWhere()));
		boolean site = run != null && run.warnsIntOverflow();
		if (site)
			run.enterSite(m_decl.getWhere());
		PSSInst value;
		try {
			PSSNamespaceInst context = new PSSNamespaceInst("", m_scope);
			context.setLexicalScope(m_lexical);
			context.setConstDecl(text);
			if (run != null)
				context.setRun(run);
			value = m_decl.newInst(context, m_data_type, false);
			// The value joins the scope only after its initializer is evaluated, so that a
			// name in the initializer never finds the constant being declared.
			PSSExpression init = m_decl.getInitExp();
			// PSS 3.1 Section 8.3: the initializer is the source of an assignment to the
			// declared type
			PSSVal init_val = null;
			if (init != null && run != null)
				run.constExpression(true);
			try {
				init_val = init == null ? null
					: PSSTyped.assign(PSSExpression.expecting(init, value, run), context, declaredType());
			} finally {
				if (init != null && run != null)
					run.constExpression(false);
			}
			context.addInst(value);
			// named as the constant in a message about the store
			value.setConstOf(constName());
			if (init_val != null)
				value.assign(init_val);
		} catch (PSSException e) {
			throw e.inConst(text);
		} finally {
			m_evaluating = false;
			if (site)
				run.leaveSite();
			if (run != null)
				run.leaveConst();
		}
		value.setReadOnly(true);
		value.setConstOf(constName());
		m_value = value;
		m_value_run = run;
		return m_value;
	}

	/** the depth of the calls of unevaluated() in progress */
	private static int s_unevaluated;

	/**
	 * Runs body with the static constants unevaluated: while it runs, resolveStatic
	 * returns the constant itself and evaluates no initializer, so a lookup by name finds
	 * the declaration of a constant without creating its value or running a function.
	 *
	 * @param body the lookup
	 * @return what body returns
	 */
	public static <T> T unevaluated(Supplier<T> body) {
		s_unevaluated++;
		try {
			return body.get();
		} finally {
			s_unevaluated--;
		}
	}

	/** True while a body of unevaluated(body) runs. */
	public static boolean unevaluated() {
		return s_unevaluated > 0;
	}

	/** The declared type of this constant: an array type when it has dimensions. */
	public PSSModel declaredType() {
		return m_decl.getDimExp() == null ? m_data_type : new PSSArrayModel(m_data_type, m_decl.getDimExp());
	}
}
