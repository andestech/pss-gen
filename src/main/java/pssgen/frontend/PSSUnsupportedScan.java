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
 * with "Syntax is not yet supported", and the PSS 3.1 constructs that PSSGen
 * parses but does not implement (lrmConstruct). Any finding of the second kind
 * stops the run, even when it is the only one: the scan finds these constructs
 * wherever they appear, also in subtrees that the visitor reaches late or not at
 * all, so the run stops before any model is built. A single finding of the first
 * kind is left to the visitor, so that its Fatal message keeps its form. An embedded
 * comment of PSS 3.1 Section 4.7.1.3 is found in the text of a triple-quoted string,
 * which no visitor method looks into; it is reported by the scan only.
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
		 * or null for a PSS 3.1 construct that PSSGen recognizes but does not implement
		 */
		public final String method;
		/** the message, without the location prefix */
		public final String text;

		/** start is the first token of the construct; its column is counted from 0 */
		Finding(Token start, String method, String text) {
			this(start.getTokenSource().getSourceName(), start.getLine(), start.getCharPositionInLine(), method, text);
		}

		/** a construct that starts inside a token, at line and col (counted from 0) */
		Finding(String file, int line, int col, String method, String text) {
			this.file = file;
			this.line = line;
			this.col = col;
			this.method = method;
			this.text = text;
		}

		/** true for a PSS 3.1 construct that PSSGen recognizes but does not implement */
		public boolean isLrmConstruct() {
			return method == null;
		}

		@Override
		public String toString() {
			String where = file + ":" + line + ":" + col + ": ";
			return method == null ? where + text : where + "PSSGenVisitor." + method + "(): " + text;
		}
	}

	// The construct labels of the PSS 3.1 constructs, each with its section.
	static final String FLOAT_CONSTANT = "floating-point constant (PSS 3.1 Section 4.6.2)";
	static final String EMBEDDED_COMMENT = "embedded comment (PSS 3.1 Section 4.7.1.3)";
	static final String ENUM_BASE_TYPE = "enum base type (PSS 3.1 Section 7.5.1)";
	public static final String FLOAT_TYPE = "floating-point type (PSS 3.1 Section 7.3)";
	static final String FLOAT_CAST = "cast to a floating-point type (PSS 3.1 Section 7.12.1)";
	static final String REFERENCE_CAST = "cast to a reference type (PSS 3.1 Section 7.12.1)";
	static final String MULTIPLE_INDEXES = "more than one index on a path element (PSS 3.1 Section 8.6.2)";
	static final String INSTANCE_REF = "instance-qualified component reference field (PSS 3.1 Section 9.1.5.3)";
	static final String OVERRIDE_ACTION = "override action declaration (PSS 3.1 Section 9.2.2)";
	static final String TEMPLATE_DECL = "template type declaration (PSS 3.1 Section 10.2)";
	static final String MONITOR_TYPE_CATEGORY = "type category monitor (PSS 3.1 Section 10.3.2)";
	static final String NUMERIC_TYPE_CATEGORY = "type category numeric (PSS 3.1 Section 10.3.2)";
	static final String TEMPLATE_INST = "template type instantiation (PSS 3.1 Section 10.4)";
	static final String ATOMIC_BLOCK = "atomic block (PSS 3.1 Section 11.3.7)";
	static final String BIND_RANGE = "range in a bind path (PSS 3.1 Section 12.3.1)";
	static final String BIND_MULTIPLE_INDEXES = "more than one index on a bind path element (PSS 3.1 Section 12.3.1)";
	static final String DYNAMIC_CONSTRAINT = "dynamic constraint (PSS 3.1 Section 13.1.1)";
	static final String GENERIC_CONSTRAINT = "generic constraint (PSS 3.1 Section 13.1.2)";
	static final String SOFT_CONSTRAINT = "soft constraint (PSS 3.1 Section 13.1.12)";
	static final String DIST_DIRECTIVE = "dist directive (PSS 3.1 Section 13.1.13)";
	static final String MONITOR = "monitor declaration (PSS 3.1 Section 16.1)";
	static final String ABSTRACT_MONITOR = "abstract monitor declaration (PSS 3.1 Section 16.1)";
	static final String COVER = "cover statement (PSS 3.1 Section 16.1)";
	static final String COMPILE_IF_PACKAGE = "compile if in a package (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_ACTION = "compile if in an action (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_COMPONENT = "compile if in a component (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_STRUCT = "compile if in a struct (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_MONITOR = "compile if in a monitor (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_PROCEDURAL = "compile if in a procedural block (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_CONSTRAINT = "compile if in a constraint (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_COVERGROUP = "compile if in a covergroup (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_OVERRIDE = "compile if in an override block (PSS 3.1 Section 19.2)";
	static final String COMPILE_IF_ANNOTATION = "compile if in an annotation (PSS 3.1 Section 19.2)";
	static final String PRE_BODY = "exec pre_body (PSS 3.1 Section 20.1.2)";
	static final String STATIC_FUNCTION = "static function (PSS 3.1 Section 20.2)";
	static final String QUALIFIED_FUNCTION_DECL = "platform qualifier on a function declaration (PSS 3.1 Section 20.2.1.3)";
	static final String CONST_PARAMETER = "const parameter (PSS 3.1 Section 20.2.3)";
	static final String NUMERIC_PARAMETER = "type category numeric (PSS 3.1 Section 20.2.5)";
	static final String EXPORT_FUNCTION = "exported function (PSS 3.1 Section 20.4.2)";
	static final String RANDOMIZE = "randomize statement (PSS 3.1 Section 20.7.12)";
	static final String YIELD = "yield statement (PSS 3.1 Section 20.7.13)";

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
		// An annotation usage is disregarded with its parameters (PSS 3.1 Section 7.13).
		if (t instanceof PSSParser.Annotation_usageContext)
			return;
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
			if (ctx instanceof PSSParser.String_literalContext) {
				Finding comment = embeddedComment((PSSParser.String_literalContext) ctx);
				if (comment != null)
					m_findings.add(comment);
				return;
			}
		}
		for (int i = 0; i < t.getChildCount(); i++) {
			walk(t.getChild(i));
		}
	}

	/**
	 * The message of a PSS 3.1 construct that PSSGen recognizes but does not implement:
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
		return PSSMessage.unsupported(label, ctx.getText());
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
	 * The construct label, with its PSS 3.1 section, of ctx when it is a PSS 3.1
	 * construct that PSSGen parses but rejects wherever it appears, or null.
	 * Floating-point types and casts to them are left out: PSSGen accepted their
	 * names as type names before PSS 2.1 reserved them, so they are reported only
	 * when they are used.
	 */
	static String lrmConstruct(ParserRuleContext ctx) {
		if (ctx instanceof PSSParser.Floating_point_numberContext)
			return FLOAT_CONSTANT;
		if (ctx instanceof PSSParser.Enum_declarationContext)
			return ((PSSParser.Enum_declarationContext) ctx).data_type() != null ? ENUM_BASE_TYPE : null;
		if (ctx instanceof PSSParser.Member_path_elemContext) {
			PSSParser.Member_path_elemContext elem = (PSSParser.Member_path_elemContext) ctx;
			int indexes = elem.expression().size() - (foreachIndex(elem) != null ? 1 : 0);
			return indexes > 1 ? MULTIPLE_INDEXES : null;
		}
		if (ctx instanceof PSSParser.Cast_expressionContext)
			return ((PSSParser.Cast_expressionContext) ctx).casting_type().reference_type() != null ? REFERENCE_CAST : null;
		if (ctx instanceof PSSParser.Type_categoryContext) {
			if (ctx.getText().equals("numeric"))
				return NUMERIC_TYPE_CATEGORY;
			return ctx.getText().equals("monitor") ? MONITOR_TYPE_CATEGORY : null;
		}
		if (ctx instanceof PSSParser.Ref_type_categoryContext)
			return ctx.getText().equals("monitor") ? MONITOR_TYPE_CATEGORY : null;
		if (ctx instanceof PSSParser.Struct_declarationContext)
			return templateDeclaration(((PSSParser.Struct_declarationContext) ctx).template_param_decl_list());
		if (ctx instanceof PSSParser.Action_declarationContext)
			return templateDeclaration(((PSSParser.Action_declarationContext) ctx).template_param_decl_list());
		if (ctx instanceof PSSParser.Component_declarationContext)
			return templateDeclaration(((PSSParser.Component_declarationContext) ctx).template_param_decl_list());
		if (ctx instanceof PSSParser.Annotation_declarationContext)
			return templateDeclaration(((PSSParser.Annotation_declarationContext) ctx).template_param_decl_list());
		if (ctx instanceof PSSParser.Type_identifier_elemContext)
			return ((PSSParser.Type_identifier_elemContext) ctx).template_param_value_list().isEmpty() ? null : TEMPLATE_INST;
		if (ctx instanceof PSSParser.Component_data_declarationContext) {
			PSSParser.Component_data_decl_qualifierContext q =
				((PSSParser.Component_data_declarationContext) ctx).component_data_decl_qualifier();
			return q != null && q.getText().equals("instance") ? INSTANCE_REF : null;
		}
		if (ctx instanceof PSSParser.Override_action_declarationContext)
			return OVERRIDE_ACTION;
		if (ctx instanceof PSSParser.Constraint_declarationContext)
			return ctx.getChild(0).getText().equals("dynamic") ? DYNAMIC_CONSTRAINT : null;
		if (ctx instanceof PSSParser.Generic_constraint_declarationContext)
			return GENERIC_CONSTRAINT;
		if (ctx instanceof PSSParser.Soft_constraint_itemContext)
			return SOFT_CONSTRAINT;
		if (ctx instanceof PSSParser.Activity_atomic_block_stmtContext)
			return ATOMIC_BLOCK;
		if (ctx instanceof PSSParser.Object_bind_item_pathContext)
			return bindPath((PSSParser.Object_bind_item_pathContext) ctx);
		if (ctx instanceof PSSParser.Dist_directiveContext)
			return DIST_DIRECTIVE;
		if (ctx instanceof PSSParser.Abstract_monitor_declarationContext)
			return ABSTRACT_MONITOR;
		if (ctx instanceof PSSParser.Monitor_declarationContext)
			return MONITOR;
		if (ctx instanceof PSSParser.Cover_stmtContext)
			return COVER;
		if (ctx instanceof PSSParser.Package_body_compile_ifContext)
			return COMPILE_IF_PACKAGE;
		if (ctx instanceof PSSParser.Action_body_compile_ifContext)
			return COMPILE_IF_ACTION;
		if (ctx instanceof PSSParser.Component_body_compile_ifContext)
			return COMPILE_IF_COMPONENT;
		if (ctx instanceof PSSParser.Struct_body_compile_ifContext)
			return COMPILE_IF_STRUCT;
		if (ctx instanceof PSSParser.Monitor_body_compile_ifContext)
			return COMPILE_IF_MONITOR;
		if (ctx instanceof PSSParser.Procedural_compile_ifContext)
			return COMPILE_IF_PROCEDURAL;
		if (ctx instanceof PSSParser.Constraint_body_compile_ifContext)
			return COMPILE_IF_CONSTRAINT;
		if (ctx instanceof PSSParser.Covergroup_body_compile_ifContext)
			return COMPILE_IF_COVERGROUP;
		if (ctx instanceof PSSParser.Override_compile_ifContext)
			return COMPILE_IF_OVERRIDE;
		if (ctx instanceof PSSParser.Annotation_body_compile_ifContext)
			return COMPILE_IF_ANNOTATION;
		if (ctx instanceof PSSParser.Exec_blockContext)
			return isPreBody(((PSSParser.Exec_blockContext) ctx).exec_kind()) ? PRE_BODY : null;
		if (ctx instanceof PSSParser.Target_code_exec_blockContext)
			return isPreBody(((PSSParser.Target_code_exec_blockContext) ctx).exec_kind()) ? PRE_BODY : null;
		if (ctx instanceof PSSParser.Procedural_randomization_stmtContext)
			return RANDOMIZE;
		if (ctx instanceof PSSParser.Procedural_yield_stmtContext)
			return YIELD;
		if (ctx instanceof PSSParser.Procedural_functionContext)
			return ((PSSParser.Procedural_functionContext) ctx).is_static != null ? STATIC_FUNCTION : null;
		if (ctx instanceof PSSParser.Function_declContext) {
			PSSParser.Function_declContext f = (PSSParser.Function_declContext) ctx;
			if (f.is_static != null)
				return STATIC_FUNCTION;
			return f.platform_qualifier() != null ? QUALIFIED_FUNCTION_DECL : null;
		}
		if (ctx instanceof PSSParser.Import_functionContext)
			return ((PSSParser.Import_functionContext) ctx).is_static != null ? STATIC_FUNCTION : null;
		if (ctx instanceof PSSParser.Target_template_functionContext)
			return ((PSSParser.Target_template_functionContext) ctx).is_static != null ? STATIC_FUNCTION : null;
		if (ctx instanceof PSSParser.Function_parameterContext)
			return ((PSSParser.Function_parameterContext) ctx).is_const != null ? CONST_PARAMETER : null;
		if (ctx instanceof PSSParser.Plain_type_categoryContext)
			return ctx.getText().equals("numeric") ? NUMERIC_PARAMETER : null;
		if (ctx instanceof PSSParser.Export_functionContext)
			return EXPORT_FUNCTION;
		return null;
	}

	/**
	 * The label of a declaration with a template parameter list, or null without one.
	 * A list with a monitor or numeric type category gives null as well: the scan then
	 * reports that category, the finer message, and the visitor reaches it through the
	 * list.
	 */
	private static String templateDeclaration(PSSParser.Template_param_decl_listContext list) {
		if (list == null)
			return null;
		for (PSSParser.Template_param_declContext p : list.template_param_decl()) {
			PSSParser.Type_param_declContext t = p.type_param_decl();
			if (t != null && t.category_type_param_decl() != null
					&& lrmConstruct(t.category_type_param_decl().type_category()) != null)
				return null;
		}
		return TEMPLATE_DECL;
	}

	private static boolean isPreBody(PSSParser.Exec_kindContext kind) {
		return kind.getText().equals("pre_body");
	}

	/**
	 * The last bracket group of elem when it is the index identifier of a foreach, or
	 * null. In 'foreach (e : ll[1][i])' the index loop of member_path_elem takes '[i]'
	 * as a second index, which PSS 3.1 B.19 also allows. It is read as the index
	 * identifier when it is a plain identifier that ends the collection of a foreach
	 * without one, as the foreach rule would read it after a single index. A single
	 * bracket group is left to the visitor, which separates it from the collection.
	 */
	static PSSParser.ExpressionContext foreachIndex(PSSParser.Member_path_elemContext elem) {
		List<PSSParser.ExpressionContext> indexes = elem.expression();
		if (indexes.size() < 2 || elem.slice_bounds() != null)
			return null;
		PSSParser.ExpressionContext last = indexes.get(indexes.size() - 1);
		if (last.getStart() != last.getStop() || last.getStart().getType() != PSSParser.ID)
			return null;
		for (ParserRuleContext p = elem.getParent(); p != null; p = p.getParent()) {
			PSSParser.ExpressionContext collection;
			if (p instanceof PSSParser.Procedural_foreach_stmtContext) {
				PSSParser.Procedural_foreach_stmtContext f = (PSSParser.Procedural_foreach_stmtContext) p;
				collection = f.index_identifier() == null ? f.expression() : null;
			} else if (p instanceof PSSParser.Activity_foreach_stmtContext) {
				PSSParser.Activity_foreach_stmtContext f = (PSSParser.Activity_foreach_stmtContext) p;
				collection = f.index_identifier() == null ? f.expression() : null;
			} else if (p instanceof PSSParser.Foreach_constraint_itemContext) {
				PSSParser.Foreach_constraint_itemContext f = (PSSParser.Foreach_constraint_itemContext) p;
				collection = f.index_identifier() == null ? f.expression() : null;
			} else {
				continue;
			}
			return collection != null && collection.getStop() == elem.getStop() ? last : null;
		}
		return null;
	}

	/** True when an index of a bind path element is a range or a list of several values. */
	private static boolean hasRange(List<PSSParser.Domain_open_range_listContext> indexes) {
		for (PSSParser.Domain_open_range_listContext l : indexes) {
			if (l.domain_open_range_value().size() != 1 || !l.domain_open_range_value(0).RANGE().isEmpty())
				return true;
		}
		return false;
	}

	/** The label of a bind path that indexes an element other than with one value, or null. */
	private static String bindPath(PSSParser.Object_bind_item_pathContext ctx) {
		List<List<PSSParser.Domain_open_range_listContext>> elems = new ArrayList<>();
		for (PSSParser.Component_path_elemContext c : ctx.component_path_elem())
			elems.add(c.domain_open_range_list());
		elems.add(ctx.object_bind_item().domain_open_range_list());
		for (List<PSSParser.Domain_open_range_listContext> e : elems) {
			if (e.size() > 1)
				return BIND_MULTIPLE_INDEXES;
		}
		for (List<PSSParser.Domain_open_range_listContext> e : elems) {
			if (hasRange(e))
				return BIND_RANGE;
		}
		return null;
	}

	/**
	 * The finding of the first embedded comment, {# ... #} or {#}, in a triple-quoted
	 * string (PSS 3.1 Section 4.7.1.3), or null. Its location is that of the '{#' and its
	 * text runs to the end of the comment or of its line, whichever comes first.
	 */
	private static Finding embeddedComment(PSSParser.String_literalContext ctx) {
		if (ctx.TRIPLE_QUOTED_STRING() == null)
			return null;
		Token token = ctx.TRIPLE_QUOTED_STRING().getSymbol();
		String text = token.getText();
		int at = text.indexOf("{#");
		if (at < 0)
			return null;
		int line = token.getLine();
		int col = token.getCharPositionInLine();
		for (int i = 0; i < at; i++) {
			if (text.charAt(i) == '\n') {
				line++;
				col = 0;
			} else {
				col++;
			}
		}
		int eol = text.indexOf('\n', at);
		if (eol < 0)
			eol = text.length() - 3;
		int close = text.startsWith("{#}", at) ? -1 : text.indexOf("#}", at + 2);
		int stop = close >= 0 && close + 2 <= eol ? close + 2 : eol;
		String comment = text.substring(at, stop).stripTrailing();
		return new Finding(token.getTokenSource().getSourceName(), line, col, null,
				PSSMessage.unsupported(EMBEDDED_COMMENT, comment));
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
			if (a.labeled_activity_stmt() == null && a.activity_bind_stmt() == null && a.stmt_terminator() == null
					&& a.activity_stmt() == null)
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
