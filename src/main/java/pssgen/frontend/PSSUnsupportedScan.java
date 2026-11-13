package pssgen.frontend;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.IntStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

import pssgen.parser.PSSParser;
import pssgen.util.PSSMessage;

/**
 * Finds, in parse trees, the constructs that PSSGenVisitor rejects as soon as it
 * visits them, whatever the rest of the input is: a rule it never builds a model
 * for, recognized by the rule alone. The visitor visits every such node (it skips
 * no subtree that can hold one), so an input with a finding never builds a model.
 * The scan does not descend into a finding, as the visitor stops there.
 *
 * Two kinds of construct are found: those that a PSSGenVisitor method rejects
 * with "Syntax is not yet supported", and the PSS 3.0 constructs that PSSGen
 * parses but does not implement (lrmConstruct). Any finding of the second kind
 * stops the run, even when it is the only one: the scan finds these constructs
 * wherever they appear, also in subtrees that the visitor reaches late or not at
 * all, so the run stops before any model is built. A single finding of the first
 * kind is left to the visitor, so that its Fatal message keeps its form.
 *
 * Constructs whose rejection depends on where they appear (types and expressions
 * in subtrees the visitor does not visit, exec blocks of structs, ...) are left to
 * the visitor.
 */
public final class PSSUnsupportedScan {

	/** one rejected construct: where it starts and what the visitor reports for it */
	public static final class Finding {
		public final String file;
		public final int line;
		public final int col;
		/**
		 * the method of PSSGenVisitor that rejects it, as its Fatal message names it,
		 * or null for a PSS 3.0 construct that PSSGen recognizes but does not implement
		 */
		public final String method;
		/** the message, without the location prefix */
		public final String text;

		/** start is the first token of the construct; its column is counted from 0 */
		Finding(Token start, String method, String text) {
			this.file = start.getTokenSource().getSourceName();
			this.line = start.getLine();
			this.col = start.getCharPositionInLine();
			this.method = method;
			this.text = text;
		}

		/** true for a PSS 3.0 construct that PSSGen recognizes but does not implement */
		public boolean isLrmConstruct() {
			return method == null;
		}

		@Override
		public String toString() {
			String where = file + ":" + line + ":" + col + ": ";
			return method == null ? where + text : where + "PSSGenVisitor." + method + "(): " + text;
		}
	}

	// The construct labels of the PSS 3.0 constructs, each with its section.
	static final String FLOAT_CONSTANT = "floating-point constant (PSS 3.0 Section 4.6.2)";
	public static final String FLOAT_TYPE = "floating-point type (PSS 3.0 Section 7.3)";
	static final String FLOAT_CAST = "cast to a floating-point type (PSS 3.0 Section 7.12.1)";
	static final String REFERENCE_CAST = "cast to a reference type (PSS 3.0 Section 7.12.1)";
	static final String MONITOR_TYPE_CATEGORY = "type category monitor (PSS 3.0 Section 11.3.2)";
	static final String ATOMIC_BLOCK = "atomic block (PSS 3.0 Section 12.3.7)";
	static final String DIST_DIRECTIVE = "dist directive (PSS 3.0 Section 16.1.11)";
	static final String MONITOR = "monitor declaration (PSS 3.0 Section 19.1.1)";
	static final String ABSTRACT_MONITOR = "abstract monitor declaration (PSS 3.0 Section 19.1.1)";
	static final String COVER = "cover statement (PSS 3.0 Section 19.1.1)";
	static final String PRE_BODY = "exec pre_body (PSS 3.0 Section 22.1.2)";
	static final String RANDOMIZE = "randomize statement (PSS 3.0 Section 22.7.12)";
	static final String YIELD = "yield statement (PSS 3.0 Section 22.7.14)";

	private final List<Finding> m_findings = new ArrayList<Finding>();

	private PSSUnsupportedScan() {
	}

	/**
	 * Returns the findings of the trees, in the order PSSGenVisitor would meet them:
	 * tree by tree, each in document order.
	 */
	public static List<Finding> scan(List<ParseTree> trees) {
		PSSUnsupportedScan s = new PSSUnsupportedScan();
		for (ParseTree t : trees) {
			s.walk(t);
		}
		return s.m_findings;
	}

	private void walk(ParseTree t) {
		if (t instanceof ParserRuleContext) {
			ParserRuleContext ctx = (ParserRuleContext) t;
			String method = rejectingMethod(ctx);
			if (method != null) {
				m_findings.add(new Finding(ctx.getStart(), method, "Syntax is not yet supported: '" + ctx.getText() + "'"));
				return;
			}
			String label = lrmConstruct(ctx);
			if (label != null) {
				m_findings.add(new Finding(ctx.getStart(), null, lrmText(ctx, label)));
				return;
			}
		}
		for (int i = 0; i < t.getChildCount(); i++) {
			walk(t.getChild(i));
		}
	}

	/**
	 * The message of a PSS 3.0 construct that PSSGen recognizes but does not implement:
	 * the line of a finding without a method, made of the location of its first token,
	 * the construct label with its section, and the text of ctx. A tree parsed from no
	 * file, such as a template reference, has no location; its message starts at the
	 * label.
	 */
	public static String lrmMessage(ParserRuleContext ctx, String label) {
		return located(ctx, lrmText(ctx, label));
	}

	/**
	 * text after the location of the first token of ctx, as a finding prints it, or text
	 * alone for a tree parsed from no file.
	 */
	static String located(ParserRuleContext ctx, String text) {
		Token start = ctx.getStart();
		if (IntStream.UNKNOWN_SOURCE_NAME.equals(start.getTokenSource().getSourceName()))
			return text;
		return new Finding(start, null, text).toString();
	}

	private static String lrmText(ParserRuleContext ctx, String label) {
		return label + " is not yet supported: '" + ctx.getText() + "'";
	}

	/**
	 * Raises the PSS-ERROR of ctx, with the line that the scan reports for it, when
	 * lrmConstruct gives ctx a label; returns otherwise.
	 */
	public static void rejectLrm(ParserRuleContext ctx) {
		String label = lrmConstruct(ctx);
		if (label != null)
			PSSMessage.Error("UNSUPPORTED", lrmMessage(ctx, label));
	}

	/**
	 * The construct label, with its PSS 3.0 section, of ctx when it is a PSS 3.0
	 * construct that PSSGen parses but rejects wherever it appears, or null.
	 * Floating-point types and casts to them are left out: PSSGen accepted their
	 * names as type names before PSS 2.1 reserved them, so they are reported only
	 * when they are used.
	 */
	static String lrmConstruct(ParserRuleContext ctx) {
		if (ctx instanceof PSSParser.Floating_point_numberContext)
			return FLOAT_CONSTANT;
		if (ctx instanceof PSSParser.Cast_expressionContext)
			return ((PSSParser.Cast_expressionContext) ctx).casting_type().reference_type() != null ? REFERENCE_CAST : null;
		if (ctx instanceof PSSParser.Type_categoryContext)
			return ctx.getText().equals("monitor") ? MONITOR_TYPE_CATEGORY : null;
		if (ctx instanceof PSSParser.Activity_atomic_block_stmtContext)
			return ATOMIC_BLOCK;
		if (ctx instanceof PSSParser.Dist_directiveContext)
			return DIST_DIRECTIVE;
		if (ctx instanceof PSSParser.Abstract_monitor_declarationContext)
			return ABSTRACT_MONITOR;
		if (ctx instanceof PSSParser.Monitor_declarationContext)
			return MONITOR;
		if (ctx instanceof PSSParser.Cover_stmtContext)
			return COVER;
		if (ctx instanceof PSSParser.Exec_blockContext)
			return isPreBody(((PSSParser.Exec_blockContext) ctx).exec_kind()) ? PRE_BODY : null;
		if (ctx instanceof PSSParser.Target_code_exec_blockContext)
			return isPreBody(((PSSParser.Target_code_exec_blockContext) ctx).exec_kind()) ? PRE_BODY : null;
		if (ctx instanceof PSSParser.Procedural_randomization_stmtContext)
			return RANDOMIZE;
		if (ctx instanceof PSSParser.Procedural_yield_stmtContext)
			return YIELD;
		return null;
	}

	private static boolean isPreBody(PSSParser.Exec_kindContext kind) {
		return kind.getText().equals("pre_body");
	}

	/**
	 * The PSSGenVisitor method that rejects ctx on entry with "Syntax is not yet
	 * supported", or null. Each predicate is the visitor method's own test.
	 */
	static String rejectingMethod(ParserRuleContext ctx) {
		if (ctx instanceof PSSParser.Extend_stmtContext)
			return "visitExtend_stmt";
		if (ctx instanceof PSSParser.Override_declarationContext)
			return "visitOverride_declaration";
		if (ctx instanceof PSSParser.Component_pool_declarationContext)
			return "visitComponent_pool_declaration";
		if (ctx instanceof PSSParser.Covergroup_declarationContext)
			return "visitCovergroup_declaration";
		if (ctx instanceof PSSParser.Typedef_declarationContext)
			return "visitTypedef_declaration";
		if (ctx instanceof PSSParser.Component_super_specContext)
			return "visitComponent_super_spec";
		if (ctx instanceof PSSParser.Action_super_specContext)
			return "visitAction_super_spec";
		if (ctx instanceof PSSParser.Struct_super_specContext)
			return "visitStruct_super_spec";
		if (ctx instanceof PSSParser.Abstract_action_declarationContext)
			return "visitAbstract_action_declaration";
		if (ctx instanceof PSSParser.Exec_super_stmtContext)
			return "visitExec_super_stmt";
		if (ctx instanceof PSSParser.Symbol_declarationContext)
			return "visitSymbol_declaration";
		if (ctx instanceof PSSParser.Forall_constraint_itemContext)
			return "visitForall_constraint_item";
		if (ctx instanceof PSSParser.Implication_constraint_itemContext)
			return "visitImplication_constraint_item";
		if (ctx instanceof PSSParser.Activity_parallel_stmtContext)
			return "visitActivity_parallel_stmt";
		if (ctx instanceof PSSParser.Activity_stmtContext) {
			PSSParser.Activity_stmtContext a = (PSSParser.Activity_stmtContext) ctx;
			if (a.labeled_activity_stmt() == null && a.activity_bind_stmt() == null && a.stmt_terminator() == null)
				return "visitActivity_stmt";
			return null;
		}
		if (ctx instanceof PSSParser.Symbol_callContext)
			return "visitSymbol_call";
		if (ctx instanceof PSSParser.Activity_replicate_stmtContext)
			return "visitActivity_replicate_stmt";
		if (ctx instanceof PSSParser.Activity_super_stmtContext)
			return "visitActivity_super_stmt";
		return null;
	}
}
