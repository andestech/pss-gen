package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.atn.DecisionInfo;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.atn.ProfilingATNSimulator;
import org.antlr.v4.runtime.tree.ParseTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;
import pssgen.parser.PSSLexer;
import pssgen.parser.PSSParser;
import pssgen.util.PSSRun;

/** What parsing costs on a large library: the lookahead of the top-level items and the trees. */
class ParseMemoryTest {

	@TempDir
	Path tmp;

	/** A component and a package whose bodies have n actions each. */
	private static String source(int n) {
		StringBuilder s = new StringBuilder();
		for (String head : new String[] {"component c {\n", "package p {\ncomponent d {\n"}) {
			s.append(head);
			for (int i = 0; i < n; ++i) s.append("action a").append(i).append(" { rand int x; }\n");
			s.append("}\n");
		}
		return s.append("}\n").toString();
	}

	/** The most tokens that a decision of the parser reads ahead in text. */
	private static long maxLookahead(String text) {
		PSSParser parser = new PSSParser(new CommonTokenStream(new PSSLexer(CharStreams.fromString(text))));
		ProfilingATNSimulator profile = new ProfilingATNSimulator(parser);
		parser.setInterpreter(profile);
		profile.setPredictionMode(PredictionMode.SLL);
		parser.model();
		assertEquals(0, parser.getNumberOfSyntaxErrors());
		long most = 0;
		for (DecisionInfo d : profile.getDecisionInfo()) most = Math.max(most, d.SLL_MaxLook);
		return most;
	}

	@Test
	void lookaheadDoesNotGrowWithTheBodies() {
		assertEquals(maxLookahead(source(3)), maxLookahead(source(60)));
	}

	@Test
	void modelReleasesTheTrees() throws Exception {
		Path file = tmp.resolve("test.pss");
		Files.write(file, source(3).getBytes(StandardCharsets.UTF_8));
		PSSRun run = new PSSRun(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
		ArrayList<ParseTree> trees = PSSGenMain.parseFiles(run, new ArrayList<String>(List.of(file.toString())));
		assertEquals(1, trees.size());
		PSSGenMain.createModel(run, trees);
		assertTrue(trees.isEmpty());
	}
}
