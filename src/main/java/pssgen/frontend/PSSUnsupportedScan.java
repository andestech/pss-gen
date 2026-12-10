package pssgen.frontend;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.antlr.v4.runtime.IntStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import pssgen.parser.PSSParser;
import pssgen.proc.PSSTargetCode;
import pssgen.util.PSSMessage;

/**
 * Finds, in parse trees, the constructs that PSSGenVisitor rejects as soon as it
 * visits them, whatever the rest of the input is: a rule it never builds a model
 * for, recognized by the rule and, for some, by the declarations around it (see
 * lrmConstruct). The visitor visits every such node (it skips no subtree that can
 * hold one), so an input with a finding never builds a model. The scan does not
 * descend into a finding, as the visitor stops there.
 *
 * Two kinds of construct are found: those that a PSSGenVisitor method rejects
 * with "Syntax is not yet supported", and the PSS 3.1 constructs that PSSGen
 * parses but does not implement (lrmConstruct). Any finding of the second kind
 * stops the run, even when it is the only one: the scan finds these constructs
 * wherever they appear, also in subtrees that the visitor reaches late or not at
 * all, so the run stops before any model is built. A single finding of the first
 * kind is left to the visitor, which reports the line of the finding when it visits
 * the construct, after any other error it meets before it. The special
 * elements of PSS 3.1 Section 4.7.1 that PSSGen does not implement are found in the
 * text of a triple-quoted string, which the visitor takes as a whole; they are
 * reported by the scan only (specialElement).
 *
 * Constructs whose rejection depends on the model or on evaluation (types and
 * expressions in subtrees the visitor does not visit, a traversal of an action handle
 * array, which is reported only when it is evaluated, ...) are left to the visitor,
 * and so is a procedural exec body of an action: the scan would not descend into it,
 * and a construct inside it is reported on its own.
 */
public final class PSSUnsupportedScan {

	/** one rejected construct: where it starts and what the visitor reports for it */
	public static final class Finding {
		public final String file;
		public final int line;
		public final int col;
		/**
		 * the method of PSSGenVisitor that rejects it, as its message names it,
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
	static final String STRING_SPECIAL_ELEMENT = "special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1)";
	static final String MUSTACHE_EXPRESSION = "mustache expression (PSS 3.1 Section 4.7.1.1)";
	static final String DIRECTIVE = "control-flow directive (PSS 3.1 Section 4.7.1.2)";
	static final String ENUM_BASE_TYPE = "enum base type (PSS 3.1 Section 7.5.1)";
	static final String MULTIDIM_ARRAY = "multidimensional array (PSS 3.1 Section 7.9.2)";
	public static final String FLOAT_TYPE = "floating-point type (PSS 3.1 Section 7.3)";
	static final String FLOAT_CAST = "cast to a floating-point type (PSS 3.1 Section 7.12.1)";
	static final String REFERENCE_CAST = "cast to a reference type (PSS 3.1 Section 7.12.1)";
	static final String REFERENCE_COLLECTION = "collection of references (PSS 3.1 Section 7.10.1)";
	static final String ENTITY_REFERENCE = "reference to an action or a flow/resource object (PSS 3.1 Section 7.10.1)";
	static final String COMPONENT_ARRAY = "multidimensional component instance array (PSS 3.1 Section 9.1.4)";
	static final String INSTANCE_REF = "instance-qualified component reference field (PSS 3.1 Section 9.1.5.3)";
	static final String OVERRIDE_ACTION = "override action declaration (PSS 3.1 Section 9.2.2)";
	static final String FLOW_REF_ARRAY = "flow object reference array (PSS 3.1 Section 9.3.4)";
	static final String RESOURCE_CLAIM = "resource claim (PSS 3.1 Section 9.4.2)";
	static final String TEMPLATE_DECL = "template type declaration (PSS 3.1 Section 10.2)";
	static final String MONITOR_TYPE_CATEGORY = "type category monitor (PSS 3.1 Section 10.3.2)";
	static final String NUMERIC_TYPE_CATEGORY = "type category numeric (PSS 3.1 Section 10.3.2)";
	static final String TEMPLATE_INST = "template type instantiation (PSS 3.1 Section 10.4)";
	static final String HANDLE_ARRAY_TRAVERSAL = "action handle array traversal (PSS 3.1 Section 11.3.2)";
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
	static final String RUN_START = "exec run_start (PSS 3.1 Section 20.1.2)";
	static final String RUN_END = "exec run_end (PSS 3.1 Section 20.1.2)";
	static final String COMPONENT_TARGET_EXEC = "target exec block in a component (PSS 3.1 Section 20.1.2)";
	static final String PROCEDURAL_BODY = "procedural exec body (PSS 3.1 Section 20.1.2)";
	static final String SUPER = "super statement (PSS 3.1 Section 20.1.4.2)";
	static final String STATIC_FUNCTION = "static function (PSS 3.1 Section 20.2)";
	static final String QUALIFIED_FUNCTION_DECL = "platform qualifier on a function declaration (PSS 3.1 Section 20.2.1.3)";
	static final String NUMERIC_PARAMETER = "type category numeric (PSS 3.1 Section 20.2.5)";
	static final String EXPORT_FUNCTION = "exported function (PSS 3.1 Section 20.4.2)";
	static final String QUOTED_TEMPLATE_MUSTACHE = "mustache in a quoted-string target template (PSS 3.1 Section 20.5)";
	static final String EXEC_FILE = "exec file (PSS 3.1 Section 20.5.2)";
	static final String EXEC_BLOCK_TAG = "exec block tag (PSS 3.1 Section 20.5.4)";
	static final String TARGET_TEMPLATE_FUNCTION = "target-template function (PSS 3.1 Section 20.6)";
	static final String RANDOMIZE = "randomize statement (PSS 3.1 Section 20.7.12)";
	static final String YIELD = "yield statement (PSS 3.1 Section 20.7.13)";

	private final List<Finding> m_findings = new ArrayList<Finding>();
	private final List<ParseTree> m_trees;
	/** the names of the component types of all trees, collected when first needed */
	private Set<String> m_components;

	private PSSUnsupportedScan(List<ParseTree> trees) {
		m_trees = trees;
	}

	/**
	 * Returns the findings of the trees, in the order PSSGenVisitor would meet them:
	 * tree by tree, each in document order.
	 */
	public static List<Finding> scan(List<ParseTree> trees) {
		PSSUnsupportedScan s = new PSSUnsupportedScan(trees);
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
			String label = ctx instanceof PSSParser.Data_instantiationContext
				? dataInstantiation((PSSParser.Data_instantiationContext) ctx) : lrmConstruct(ctx);
			if (label != null) {
				m_findings.add(new Finding(ctx.getStart(), null, lrmText(ctx, label)));
				return;
			}
			if (ctx instanceof PSSParser.String_literalContext) {
				Finding element = specialElement((PSSParser.String_literalContext) ctx);
				if (element != null)
					m_findings.add(element);
				return;
			}
		}
		for (int i = 0; i < t.getChildCount(); i++) {
			walk(t.getChild(i));
		}
	}

	/**
	 * The label of a data field declared with more than one dimension, or of an array of
	 * references, or null. A component instance array of more than one dimension has its
	 * own label (PSS 3.1 Section 9.1.4); its type may be declared in any input file, so
	 * the component types of all trees are looked up.
	 */
	private String dataInstantiation(PSSParser.Data_instantiationContext ctx) {
		String label = lrmConstruct(ctx);
		if (label != MULTIDIM_ARRAY)
			return label;
		// A type name parses as a type_identifier or as an enum type; its text, without
		// a qualifying package, is the name of the type.
		String type = ((PSSParser.Data_declarationContext) ctx.getParent()).data_type().getText();
		int at = type.lastIndexOf("::");
		return componentNames().contains(at < 0 ? type : type.substring(at + 2)) ? COMPONENT_ARRAY : label;
	}

	private Set<String> componentNames() {
		if (m_components == null) {
			m_components = new HashSet<String>();
			for (ParseTree t : m_trees)
				collectComponents(t, m_components);
		}
		return m_components;
	}

	private static void collectComponents(ParseTree t, Set<String> names) {
		if (t instanceof PSSParser.Component_declarationContext)
			names.add(((PSSParser.Component_declarationContext) t).component_identifier().getText());
		for (int i = 0; i < t.getChildCount(); i++)
			collectComponents(t.getChild(i), names);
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
		return located(ctx.getStart(), text);
	}

	/** text after the file, line and column of start, as {@link #located(ParserRuleContext, String)} gives them. */
	static String located(Token start, String text) {
		if (IntStream.UNKNOWN_SOURCE_NAME.equals(start.getTokenSource().getSourceName()))
			return text;
		return new Finding(start, null, text).toString();
	}

	/**
	 * The source text of ctx on one line: its tokens in order, with one space between two
	 * tokens that the source separates by white space or a comment, and none between two
	 * that it writes together.
	 */
	static String sourceText(ParserRuleContext ctx) {
		StringBuilder text = new StringBuilder();
		sourceText(ctx, text, new Token[1]);
		return text.toString();
	}

	private static void sourceText(ParseTree tree, StringBuilder text, Token[] previous) {
		if (tree instanceof TerminalNode) {
			Token t = ((TerminalNode) tree).getSymbol();
			if (t.getType() == Token.EOF)
				return;
			if (previous[0] != null && t.getStartIndex() != previous[0].getStopIndex() + 1)
				text.append(' ');
			text.append(t.getText());
			previous[0] = t;
			return;
		}
		for (int i = 0; i < tree.getChildCount(); i++)
			sourceText(tree.getChild(i), text, previous);
	}

	private static String lrmText(ParserRuleContext ctx, String label) {
		// A collection of references is quoted with its spaces: glued, 'ref C' reads as
		// the one name 'refC'. An array field or variable is quoted with its declaration,
		// which names the reference type.
		if (label != REFERENCE_COLLECTION)
			return PSSMessage.unsupported(label, ctx.getText());
		boolean field = ctx instanceof PSSParser.Data_instantiationContext
				|| ctx instanceof PSSParser.Procedural_data_instantiationContext;
		return PSSMessage.unsupported(label, sourceText(field ? ctx.getParent() : ctx));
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
	 * construct that PSSGen parses but rejects, or null. Most labels follow from the
	 * rule of ctx alone. Two depend on its ancestors: an exec block is labeled by the
	 * type it is declared in (execBlock), and a super statement in a function body
	 * gets no label, as the visitor reports it as an error of PSS 3.1 Section 20.1.4.2.
	 * Floating-point types and casts to them are left out: PSSGen accepted their
	 * names as type names before PSS 2.1 reserved them, so they are reported only
	 * when they are used. A data field of more than one dimension gets the label of
	 * any such array here: only the scan, which knows the component types of all
	 * input files, names a component instance array apart.
	 */
	static String lrmConstruct(ParserRuleContext ctx) {
		if (ctx instanceof PSSParser.Floating_point_numberContext)
			return FLOAT_CONSTANT;
		if (ctx instanceof PSSParser.Enum_declarationContext)
			return ((PSSParser.Enum_declarationContext) ctx).data_type() != null ? ENUM_BASE_TYPE : null;
		if (ctx instanceof PSSParser.Data_instantiationContext)
			return arrayLabel(ctx, ((PSSParser.Data_instantiationContext) ctx).array_dim().size(),
				((PSSParser.Data_declarationContext) ctx.getParent()).data_type());
		if (ctx instanceof PSSParser.Procedural_data_instantiationContext)
			return arrayLabel(ctx, ((PSSParser.Procedural_data_instantiationContext) ctx).array_dim().size(),
				((PSSParser.Procedural_data_declarationContext) ctx.getParent()).data_type());
		if (ctx instanceof PSSParser.Action_handle_array_instanceContext)
			return ((PSSParser.Action_handle_array_instanceContext) ctx).array_dim().size() > 1 ? MULTIDIM_ARRAY : null;
		if (ctx instanceof PSSParser.Flow_ref_field_declarationContext) {
			for (PSSParser.Object_ref_fieldContext f : ((PSSParser.Flow_ref_field_declarationContext) ctx).object_ref_field()) {
				if (!f.array_dim().isEmpty())
					return FLOW_REF_ARRAY;
			}
			return null;
		}
		if (ctx instanceof PSSParser.Resource_ref_field_declarationContext)
			return RESOURCE_CLAIM;
		if (ctx instanceof PSSParser.Cast_expressionContext)
			return ((PSSParser.Cast_expressionContext) ctx).casting_type().reference_type() != null ? REFERENCE_CAST : null;
		if (ctx instanceof PSSParser.Collection_typeContext)
			return holdsReference(ctx) && !illegalThere(ctx) ? REFERENCE_COLLECTION : null;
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
			return execBlock(((PSSParser.Exec_blockContext) ctx).exec_kind(), ctx);
		if (ctx instanceof PSSParser.Target_code_exec_blockContext)
			return execBlock(((PSSParser.Target_code_exec_blockContext) ctx).exec_kind(), ctx);
		if (ctx instanceof PSSParser.Target_file_exec_blockContext)
			return EXEC_FILE;
		if (ctx instanceof PSSParser.Exec_block_tagContext)
			return EXEC_BLOCK_TAG;
		if (ctx instanceof PSSParser.Exec_super_stmtContext)
			return inFunctionBody(ctx) ? null : SUPER;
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
			return ((PSSParser.Target_template_functionContext) ctx).is_static != null ? STATIC_FUNCTION : TARGET_TEMPLATE_FUNCTION;
		if (ctx instanceof PSSParser.Plain_type_categoryContext)
			return ctx.getText().equals("numeric") ? NUMERIC_PARAMETER : null;
		if (ctx instanceof PSSParser.Export_functionContext)
			return EXPORT_FUNCTION;
		return null;
	}

	/**
	 * The label of ctx, a field or variable declared with dims array dimensions of the
	 * type type: an array of more than one dimension, or an array of references outside
	 * an annotation (see illegalThere); null for none.
	 */
	private static String arrayLabel(ParserRuleContext ctx, int dims, PSSParser.Data_typeContext type) {
		if (dims > 1)
			return MULTIDIM_ARRAY;
		return dims == 1 && type.reference_type() != null && !illegalThere(ctx) ? REFERENCE_COLLECTION : null;
	}

	/**
	 * True when the collection type ctx is illegal where it is, whatever it holds, which
	 * the visitor reports: the type of a const function parameter, or a part of it (PSS
	 * 3.1 Section 20.2.3 b)), or in an annotation declaration, whose attributes are of
	 * plain-data types (Section 7.13).
	 */
	private static boolean illegalThere(ParserRuleContext ctx) {
		ParserRuleContext param = ctx.getParent();
		while (param instanceof PSSParser.Data_typeContext || param instanceof PSSParser.Collection_typeContext
				|| param instanceof PSSParser.List_typeContext || param instanceof PSSParser.Array_typeContext
				|| param instanceof PSSParser.Map_typeContext || param instanceof PSSParser.Set_typeContext)
			param = param.getParent();
		if (param instanceof PSSParser.Function_parameterContext && ((PSSParser.Function_parameterContext) param).is_const != null)
			return true;
		for (ParserRuleContext p = ctx.getParent(); p != null; p = p.getParent()) {
			if (p instanceof PSSParser.Annotation_declarationContext)
				return true;
		}
		return false;
	}

	/** True when a reference type is among the element, key and value types of the collection type t. */
	private static boolean holdsReference(ParseTree t) {
		if (t instanceof PSSParser.Reference_typeContext)
			return true;
		for (int i = 0; i < t.getChildCount(); i++) {
			if (holdsReference(t.getChild(i)))
				return true;
		}
		return false;
	}

	/** True when text is a decimal number without underscores and without a leading 0. */
	static boolean isPlainDecimal(String text) {
		return text.matches("0|[1-9][0-9]*");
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

	/**
	 * The label of an exec block of kind, written as a target template or not, or null.
	 * exec pre_body, run_start and run_end are reported in every type. In a struct or
	 * flow/resource object type, and in a component type, the other kinds that PSS 3.1
	 * Section 20.1.2 allows there and PSSGen does not keep are reported: pre_solve,
	 * post_solve, header and declaration in a struct; header and declaration, target
	 * exec kinds, in a component. A kind the section does not allow in the type is left
	 * to the type's model, which rejects it as an exec block of the wrong type. A block
	 * in a form that its kind may not take, in any type, gets no label: the visitor
	 * reports a procedural header or declaration block (Section 20.1.2 allows them only
	 * as target templates) and a target-template block of a solve kind (Section 20.5
	 * allows target templates only for target exec kinds) as errors. exec init is left
	 * to the visitor, whose message names init_up instead.
	 */
	private static String execBlock(PSSParser.Exec_kindContext kind, ParserRuleContext block) {
		if (kind.ID() != null)
			return null;
		String k = kind.getText();
		if (isIllegalExecForm(k, block))
			return null;
		if (k.equals("pre_body"))
			return PRE_BODY;
		if (k.equals("run_start"))
			return RUN_START;
		if (k.equals("run_end"))
			return RUN_END;
		ParserRuleContext owner = block.getParent();
		while (!(owner instanceof PSSParser.Struct_declarationContext || owner instanceof PSSParser.Action_declarationContext
				|| owner instanceof PSSParser.Component_declarationContext)) {
			owner = owner.getParent();
			if (owner == null)
				return null;
		}
		boolean target = k.equals("header") || k.equals("declaration");
		if (owner instanceof PSSParser.Struct_declarationContext)
			return target || k.equals("pre_solve") || k.equals("post_solve") ? structExec(k) : null;
		if (owner instanceof PSSParser.Component_declarationContext && target)
			return COMPONENT_TARGET_EXEC;
		return null;
	}

	/**
	 * True when block, an exec block of kind as written, has a form that its kind may not
	 * take in any type: a procedural header or declaration block (PSS 3.1 Section 20.1.2
	 * allows them only as target templates) or a target template of a solve exec kind
	 * (Section 20.5 allows target templates only for target exec kinds).
	 */
	static boolean isIllegalExecForm(String kind, ParserRuleContext block) {
		if (block instanceof PSSParser.Target_code_exec_blockContext)
			return isSolveExecKind(kind);
		return kind.equals("header") || kind.equals("declaration");
	}

	/**
	 * True when kind, an exec kind as written, is a solve exec kind (init_down, init_up,
	 * pre_solve, post_solve, pre_body), which PSS 3.1 Section 20.5 does not allow as a
	 * target template.
	 */
	static boolean isSolveExecKind(String kind) {
		return kind.equals("init_down") || kind.equals("init_up") || kind.equals("pre_solve")
			|| kind.equals("post_solve") || kind.equals("pre_body");
	}

	/** The label of an exec block of kind in a struct or flow/resource object type. */
	static String structExec(String kind) {
		return "exec " + kind + " in a struct or flow/resource object type (PSS 3.1 Section 20.1.2)";
	}

	/** True when ctx is in the body of a function definition. */
	static boolean inFunctionBody(ParserRuleContext ctx) {
		for (ParserRuleContext p = ctx.getParent(); p != null; p = p.getParent()) {
			if (p instanceof PSSParser.Procedural_functionContext)
				return true;
		}
		return false;
	}

	/**
	 * The last bracket group of elem when it is the index identifier of a foreach, or
	 * null. In 'foreach (e : ll[1][i])' the index loop of member_path_elem takes '[i]'
	 * as a second index, which PSS 3.1 B.19 also allows. It is read as the index
	 * identifier when it is a plain identifier that ends the collection of a foreach
	 * without one, as the foreach rule would read it after a single index; the visitor
	 * keeps the other bracket groups as subscripts. A single bracket group is left to
	 * the visitor, which separates it from the collection.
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
	 * The finding of the first special element of ctx, a triple-quoted string, that PSSGen
	 * does not implement (PSS 3.1 Section 4.7.1), or null. An embedded comment, {# ... #}
	 * or {#} (Section 4.7.1.3, see nextComment), is skipped with the special elements in
	 * it, and an unterminated one ends the scan, as PSSGenVisitor reports it. A
	 * control-flow directive {% ... %} (Section 4.7.1.2) is reported in every
	 * triple-quoted string. A mustache {{...}} is reported in a
	 * string expression, which PSSGen does not expand, and in a target template when its
	 * text is not a reference that PSSGen expands (PSSTargetCode.REFERENCE); in any other
	 * triple-quoted string it is text, and the elements inside it are found.
	 * <p>
	 * The string is read from left to right. A mustache runs from a '{{' to the first '}}'
	 * after it, and it opens at the last '{{' before that '}}': in '{{ a {{x}}' the first
	 * '{{' is text. A '{{' that no '}}' follows before the next comment is text
	 * (mustacheClose). A mustache of a target template
	 * with a third '{' before it, '{{{x}}}', is left to PSSGenVisitor, which rejects it
	 * (braceRunMustache). A comment or a directive opens at the last brace of a run, so
	 * '{{#' is '{' and a comment. The location is that of the element's opening braces,
	 * and the text runs to the end of the element or of its line, whichever comes first.
	 */
	private static Finding specialElement(PSSParser.String_literalContext ctx) {
		if (ctx.TRIPLE_QUOTED_STRING() == null)
			return null;
		boolean expression = ctx.getParent() instanceof PSSParser.PrimaryContext;
		boolean template = ctx.getParent() instanceof PSSParser.Target_code_exec_blockContext;
		Token token = ctx.TRIPLE_QUOTED_STRING().getSymbol();
		String text = token.getText();
		int end = text.length() - 3;
		int i = 3;
		while (i < end) {
			if (text.charAt(i) != '{') {
				i++;
				continue;
			}
			int run = i;
			while (run < end && text.charAt(run) == '{')
				run++;
			char next = run < end ? text.charAt(run) : 0;
			if (next == '#') {
				int stop = commentEnd(text, run - 1, end);
				if (stop < 0)
					return null;
				i = stop;
				continue;
			}
			if (next == '%') {
				int close = text.indexOf("%}", run + 1);
				return stringFinding(token, run - 1, close < 0 ? -1 : close + 2, DIRECTIVE);
			}
			int open = run - 2;
			int close = open >= i ? mustacheClose(text, run) : -1;
			int later = close < 0 ? -1 : text.indexOf("{{", run);
			if (close >= 0 && (later < 0 || later > close)) {
				if (expression)
					return stringFinding(token, open, close + 2, STRING_SPECIAL_ELEMENT);
				if (template && open == i && !PSSTargetCode.REFERENCE.matcher(text.substring(open + 2, close)).matches())
					return stringFinding(token, open, close + 2, MUSTACHE_EXPRESSION);
			}
			i = run;
		}
		return null;
	}

	/**
	 * The located text of an error for the first mustache of token, a triple-quoted target
	 * template, that has a third '{' before it, as in '{{{x}}}', or null. The mustache is
	 * found as specialElement finds it. PSS 3.1 Section 4.7.1.1 defines a mustache as
	 * '{{expression}}' and Section 4.7 gives a brace no escape, so it defines no reading of
	 * such a run: read from its first '{{', the expression starts with '{'; read from its
	 * last, the first brace is text. The text runs from the first brace of the run to the
	 * last brace of the run of '}' that ends the mustache, or to the end of its line.
	 */
	public static String braceRunMustache(Token token) {
		String text = token.getText();
		int end = text.length() - 3;
		int i = 3;
		while (i < end) {
			if (text.charAt(i) != '{') {
				i++;
				continue;
			}
			int run = i;
			while (run < end && text.charAt(run) == '{')
				run++;
			char next = run < end ? text.charAt(run) : 0;
			if (next == '#') {
				int stop = commentEnd(text, run - 1, end);
				if (stop < 0)
					return null;
				i = stop;
				continue;
			}
			if (next == '%')
				return null;
			int close = run - 2 >= i ? mustacheClose(text, run) : -1;
			int later = close < 0 ? -1 : text.indexOf("{{", run);
			if (close >= 0 && (later < 0 || later > close) && run - i > 2) {
				int stop = close + 2;
				while (stop < end && text.charAt(stop) == '}')
					stop++;
				return stringFinding(token, i, stop, "A mustache has no third '{' before it, as the LRM"
						+ " defines no reading of a run of three or more braces: '%s'").toString();
			}
			i = run;
		}
		return null;
	}

	/**
	 * The index of the first '}}' after index run of text, the text of a triple-quoted
	 * string, that comes before the next embedded comment, or -1. The text around a
	 * comment is expanded piece by piece (uncommentedPieces), so a mustache does not run
	 * into a comment, and a '}}' in or after the comment does not end it.
	 */
	private static int mustacheClose(String text, int run) {
		int close = text.indexOf("}}", run);
		int comment = nextComment(text, run);
		return close < 0 || comment >= 0 && close + 2 > comment ? -1 : close;
	}

	/**
	 * The end of the embedded comment (PSS 3.1 Section 4.7.1.3) whose '{#' starts at index
	 * at of text, the text of a triple-quoted string whose closing quotes start at index
	 * end: the index after it, or -1 when it has no end. A comment '{# ... #}' ends with the
	 * first '#}' after its '{#', so '{##}' is empty and in '{# a {#} b #}' the '#}' of
	 * '{#}' ends it. A comment '{#}' ends with its line: the new line that ends the line,
	 * a CR before it included, is no part of it and stays in the text, as every character
	 * outside a special element does (Section 4.7).
	 */
	static int commentEnd(String text, int at, int end) {
		if (text.startsWith("{#}", at)) {
			int eol = text.indexOf('\n', at + 3);
			if (eol < 0 || eol > end)
				return end;
			return eol > at + 3 && text.charAt(eol - 1) == '\r' ? eol - 1 : eol;
		}
		int close = text.indexOf("#}", at + 2);
		return close < 0 || close + 2 > end ? -1 : close + 2;
	}

	/**
	 * The '{' that opens the first embedded comment of text, the text of a triple-quoted
	 * string, at or after index from, or -1. A comment opens at the last brace of a run,
	 * so '{{#' is '{' and a comment, and a run of braces before any other character is
	 * text or a mustache, which holds no comment.
	 */
	private static int nextComment(String text, int from) {
		int end = text.length() - 3;
		for (int i = from; i < end; ) {
			if (text.charAt(i) != '{') {
				i++;
				continue;
			}
			int run = i;
			while (run < end && text.charAt(run) == '{')
				run++;
			if (run < end && text.charAt(run) == '#')
				return run - 1;
			i = run;
		}
		return -1;
	}

	/**
	 * The text of token, a triple-quoted string, between its quotes, split at its embedded
	 * comments (PSS 3.1 Section 4.7.1.3), which are left out: the pieces of text before,
	 * between and after them, in order. A string with no comment is one piece. The pieces
	 * are expanded one by one, so the braces on the two sides of a comment form no
	 * mustache: '{{#c#}{x}}' is the text '{{x}}'. An unterminated comment ends the text.
	 */
	public static List<String> uncommentedPieces(String token) {
		List<String> pieces = new ArrayList<>();
		int end = token.length() - 3;
		int pos = 3;
		while (true) {
			int at = nextComment(token, pos);
			if (at < 0) {
				pieces.add(token.substring(pos, end));
				return pieces;
			}
			pieces.add(token.substring(pos, at));
			pos = commentEnd(token, at, end);
			if (pos < 0)
				return pieces;
		}
	}

	/**
	 * The located text of an error for the first embedded comment of token, a
	 * triple-quoted string, that has no end: a '{#' that no '#}' follows (PSS 3.1 Section
	 * 4.7.1.3), or null.
	 */
	public static String unterminatedComment(Token token) {
		String text = token.getText();
		int end = text.length() - 3;
		for (int at = nextComment(text, 3); at >= 0; ) {
			int stop = commentEnd(text, at, end);
			if (stop < 0)
				return stringFinding(token, at, -1, "An embedded comment '{#' ends with the next '#}',"
						+ " and none follows it: '%s'").toString();
			at = nextComment(text, stop);
		}
		return null;
	}

	/**
	 * The finding of label for the special element that starts at index at of the text of
	 * token, a triple-quoted string, and ends before index stop, or at the end of its line
	 * when stop is -1 or past that line. A label that holds '%s' is the whole message, with
	 * the element in its place; any other is that of an [UNSUPPORTED] construct.
	 */
	private static Finding stringFinding(Token token, int at, int stop, String label) {
		String text = token.getText();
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
		String element = text.substring(at, stop >= 0 && stop <= eol ? stop : eol).stripTrailing();
		return new Finding(token.getTokenSource().getSourceName(), line, col, null,
				label.contains("%s") ? label.replace("%s", element) : PSSMessage.unsupported(label, element));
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
					&& a.activity_stmt() == null && a.activity_super_stmt() == null)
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
