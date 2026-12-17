package pssgen.cli;

import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.*;
import org.antlr.v4.runtime.atn.ATN;
import org.antlr.v4.runtime.atn.ParserATNSimulator;
import org.antlr.v4.runtime.atn.PredictionContextCache;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.dfa.DFA;
import org.antlr.v4.runtime.misc.ParseCancellationException;

import java.io.IOException;
import java.io.PrintStream;
import java.util.*;

import pssgen.frontend.PSSGenVisitor;
import pssgen.frontend.PSSUnsupportedScan;
import pssgen.frontend.VerboseListener;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSFunctionInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSModel;
import pssgen.parser.PSSLexer;
import pssgen.parser.PSSParser;
import pssgen.solver.PSSFlowConsumers;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSGenMain {
	public static void main(String[] args) throws Exception {
		PSSRun run = new PSSRun(System.out);
		try {
			PSSGenOpt opt = new PSSGenOpt(args, run);

			ArrayList<ParseTree> tree_list = parseFiles(run, opt.input_flist());
			PSSModel             model     = createModel(run, tree_list);
			PSSActionInst        inst      = traverseRootAction(run, model, opt.root_action());

			realizeTest(run, inst, opt.output_file());
		} catch (PSSException e) { exit(run, e); }
		catch (StackOverflowError e) { exit(run, stackRanOut(run, e)); }
	}

	/**
	 * Runs one generation in this JVM with the command-line arguments args: messages
	 * and reports go to out, the stack trace of a wrapped exception to err. Returns
	 * the exit status the command line would have; never ends the JVM. A stack
	 * of the Java VM that runs out in a function call or an action traversal is a
	 * PSS-ERROR (stackRanOut). Other exceptions that are not PSSException propagate, as
	 * they end the command line. main does not call this method, so that the stack
	 * traces of those exceptions stay as they are.
	 */
	public static int run(String[] args, PrintStream out, PrintStream err) throws Exception {
		PSSRun run = new PSSRun(out);
		boolean done = false;
		try {
			PSSGenOpt opt = new PSSGenOpt(args, run);

			ArrayList<ParseTree> tree_list = parseFiles(run, opt.input_flist());
			PSSModel             model     = createModel(run, tree_list);
			PSSActionInst        inst      = traverseRootAction(run, model, opt.root_action());

			realizeTest(run, inst, opt.output_file());
			done = true;
			return 0;
		} catch (PSSException e) {
			return report(run, e, out, err);
		} catch (StackOverflowError e) {
			return report(run, stackRanOut(run, e), out, err);
		} finally {
			if (!done) run.test().abandon();
		}
	}

	/** Parses the files flist in order; the result holds one tree per file. */
	public static ArrayList<ParseTree> parseFiles(PSSRun run, ArrayList<String> flist) throws Exception {
		ArrayList<ParseTree> tree_list = new ArrayList<ParseTree>();
		// The files share one prediction cache, which makes the later ones parse fast. It
		// grows to more than 100 MB on a large library, so it must not outlive this method
		// as the static cache of the generated parser would.
		ATN atn = PSSParser._ATN;
		DFA[] decisions = new DFA[atn.getNumberOfDecisions()];
		for (int i = 0; i < decisions.length; ++i) decisions[i] = new DFA(atn.getDecisionState(i), i);
		PredictionContextCache contexts = new PredictionContextCache();

		for (String file : flist) {
			CharStream input = null;
			ParseTree  tree  = null;
			try {
				run.log().Info("parse file '" + file + "'");
				run.readSource(file);
				input = CharStreams.fromFileName(file);
			} catch (IOException e) {
				PSSMessage.Error("INPUT", "cannot read input file '" + file + "'");
			}
			if (null == input) PSSMessage.Error("", "Fail to read '" + file + "'");

			PSSLexer          lexer  = new PSSLexer          (input );
			CommonTokenStream tokens = new CommonTokenStream (lexer );
			PSSParser         parser = new PSSParser         (tokens);
			parser.setInterpreter(new ParserATNSimulator(parser, atn, decisions, contexts));
			// Most nodes have one child, and a child list is created with room for ten.
			parser.setTrimParseTree(true);

			// A character the lexer cannot match is dropped with a PSS-WARNING.
			lexer.removeErrorListeners();
			lexer.addErrorListener(VerboseListener.warning(file, run.log()));

			// Enhance performance by starting with SLL then failing to combined SLL/LL (Two-Stage Parsing)
			// See https://www.antlr.org/api/Java/org/antlr/v4/runtime/atn/ParserATNSimulator.html
			try {
				parser.getInterpreter().setPredictionMode(PredictionMode.SLL);
				parser.removeErrorListeners();
				parser.setErrorHandler(new BailErrorStrategy());
				tree = parser.model();
			} catch (ParseCancellationException ex) {
				// Retry with LL mode
				tokens.seek(0); // rewind
				parser.reset();
				parser.removeErrorListeners();
				parser.addErrorListener(new VerboseListener(file, run.log()));
				// The default strategy reports every error to the listener; BailErrorStrategy
				// would end a token mismatch with an unreported ParseCancellationException.
				parser.setErrorHandler(new DefaultErrorStrategy());
				parser.getInterpreter().setPredictionMode(PredictionMode.LL);
				tree = parser.model();
			}
			// Parsing stops after the last complete declaration; what follows is ignored,
			// which existing patterns rely on (a stray closing brace, for example).
			Token rest = tokens.LT(1);
			if (rest.getType() != Token.EOF) {
				run.log().Warning("[SYNTAX] " + file + ":" + rest.getLine() + ":" + rest.getCharPositionInLine()
					+ " : text after the last declaration is ignored, from '" + rest.getText() + "'");
			}

			tree_list.add(tree);
		}

		return tree_list;
	}

	/**
	 * Builds the model of the parsed files. Empties tree_list: the trees of a large
	 * library take more memory than its model, so each is dropped once it is visited.
	 */
	public static PSSModel createModel(PSSRun run, ArrayList<ParseTree> tree_list) {
		run.log().Info("createModel");
		PSSModel      model = new PSSModel("");
		PSSGenVisitor eval  = new PSSGenVisitor(model);

		run.log().Debug("tree_list.size = " + tree_list.size());
		// With several such constructs, all of them are reported at once. A single one
		// is left to the visitor, which reports the same line, unless it is a PSS 3.1
		// construct: its PSS-ERROR is the line of the finding.
		List<PSSUnsupportedScan.Finding> unsupported = PSSUnsupportedScan.scan(tree_list);
		if (unsupported.size() > 1) {
			StringBuilder msg = new StringBuilder(unsupported.size() + " unsupported constructs:");
			for (PSSUnsupportedScan.Finding f : unsupported) {
				msg.append("\n").append(f);
			}
			PSSMessage.Error("UNSUPPORTED", msg.toString());
		} else if (unsupported.size() == 1 && unsupported.get(0).isLrmConstruct()) {
			PSSMessage.Error("UNSUPPORTED", unsupported.get(0).toString());
		}
		for (int i = 0; i < tree_list.size(); ++i) {
			eval.visit(tree_list.set(i, null));
		}
		tree_list.clear();
		eval.checkImports();
		eval.resolveWidths(run);
		eval.checkAnnotations();
		eval.checkLabelNames();
		eval.checkArrayElementTypes();
		eval.checkMutableFields();
		eval.checkObjectFields();
		eval.checkReferenceTypes();
		eval.checkDomainBounds();
		eval.checkActionInitializers();

		return model;
	}

	public static PSSActionInst traverseRootAction(PSSRun run, PSSModel model, String root_action) {
		run.log().Info("traverseRootAction");
		PSSModel root = model.findObject(root_action);
		if (root == null) PSSMessage.Error("MAIN-0001", "Cannot find root action '" + root_action + "'");
		if (!(root instanceof PSSActionModel)) PSSMessage.Error("MAIN-0002", "Root '" + root_action + "' is not an action");
		PSSActionModel action_model = (PSSActionModel) root;

		PSSComponentModel comp_model = action_model.getComp();
		PSSComponentInst  solution   = comp_model.declInst(comp_model.getId(), true, run);
		solution.init_down();
		solution.init_up();
		// The init_up block of one component may write a field of another (PSS 3.1
		// Section 20.1.3), so the tree is constructed only after the last of them.
		run.endConstruction();

		PSSActionInst inst = action_model.declInst(true);
		solution.addInst(inst);
		action_model.traverse(inst);
		// PSS 3.1 Section 13.4.3: the scenario is complete, and the flow objects have the
		// values the output prints; the constraints of the actions that input them are
		// checked on those values
		PSSFlowConsumers.of(run).complete();

		return inst;
	}

	public static void realizeTest(PSSRun run, PSSActionInst inst, String output_file) throws Exception {
		run.log().Info("realizeTest");
		run.test().open(output_file);
		inst.execute();
		run.test().close();
	}

	/**
	 * Prints the cause's stack trace (err) or the report (out) and returns the
	 * exception's status.
	 */
	private static int report(PSSRun run, PSSException e, PrintStream out, PrintStream err) {
		e.setStartTime(run.log().startTime());
		if (e.getCause() != null) e.getCause().printStackTrace(err);
		if (e.getReport() != null) out.print(e.getReport());
		return e.getStatus();
	}

	/**
	 * The PSS-ERROR of a run whose function calls or action traversals nest deeper than
	 * the stack of the Java VM holds. It names the innermost of them that recorded itself,
	 * which need not be the one that recurses, and how many of each kind did, which shows
	 * the kind that nests. e itself is thrown when the stack ran out in neither.
	 */
	private static PSSException stackRanOut(PSSRun run, StackOverflowError e) {
		Object end = run.stackEnd();
		if (end == null)
			throw e;
		String what = end instanceof PSSFunctionInst
			? ((PSSFunctionInst) end).where() + "The call of function '" + ((PSSFunctionInst) end).name() + "'"
			: "The traversal of action '" + ((PSSActionInst) end).getType() + "'";
		return (PSSException) PSSException.error("STACK", what + " uses up the stack of the Java VM (open function calls: "
			+ run.stackCalls() + ", open traversals of sub-actions: " + run.stackTraversals()
			+ "); a recursion that ends needs a larger stack (java -Xss<size>)", System.currentTimeMillis());
	}

	/** Reports e as report does on stdout and stderr, then exits with its status. */
	private static void exit(PSSRun run, PSSException e) {
		System.exit(report(run, e, System.out, System.err));
	}
}
