/*******************************************************************************
 * Copyright (c) 2022 Avaloq Group AG.
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.lsp4e.test.semanticTokens;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.lsp4e.LanguageServerWrapper;
import org.eclipse.lsp4e.LanguageServiceAccessor;
import org.eclipse.lsp4e.test.utils.AbstractTestWithProject;
import org.eclipse.lsp4e.test.utils.TestUtils;
import org.eclipse.lsp4e.tests.mock.MockLanguageServerFactory;
import org.eclipse.lsp4j.SemanticTokens;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.tests.harness.util.DisplayHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class SemanticHighlightReconcilerStrategyTest extends AbstractTestWithProject {

	private Shell shell;

	@BeforeEach
	public void setUp() {
		shell = new Shell();
	}

	@Test
	public void testKeyword(MockLanguageServerFactory factory) throws CoreException {
		List<String> tokenTypes = List.of("keyword");
		List<String> tokenModifiers = List.of("obsolete");
		SemanticTokensTestUtil.setSemanticTokensLegend(tokenTypes, tokenModifiers, factory);
		
		final var semanticTokens = new SemanticTokens();
		semanticTokens.setData(SemanticTokensTestUtil.keywordSemanticTokens());

		factory.withConfiguration((idx, server) -> {
			server.getTextDocumentService().setSemanticTokens(semanticTokens);
		});

		IFile file = TestUtils.createUniqueTestFile(project, "lsptm", SemanticTokensTestUtil.keywordText);
		ITextViewer textViewer = TestUtils.openTextViewer(file);

		Display display = shell.getDisplay();
		DisplayHelper.sleep(display, 2_000); // Give some time to the editor to update

		StyleRange[] styleRanges = textViewer.getTextWidget().getStyleRanges();
		var backgroundColor = textViewer.getTextWidget().getBackground();

		assertEquals(6, styleRanges.length);

		assertEquals(0, styleRanges[0].start);
		assertEquals(4, styleRanges[0].length);
		assertNotEquals(styleRanges[0].foreground, backgroundColor);

		assertEquals(4, styleRanges[1].start);
		assertEquals(11, styleRanges[1].length);
		assertNotEquals(styleRanges[1].foreground, backgroundColor);

		assertEquals(15, styleRanges[2].start);
		assertEquals(4, styleRanges[2].length);
		assertNotEquals(styleRanges[2].foreground, backgroundColor);

		assertEquals(19, styleRanges[3].start);
		assertEquals(5, styleRanges[3].length);
		assertNotEquals(styleRanges[3].foreground, backgroundColor);

		assertEquals(24, styleRanges[4].start);
		assertEquals(7, styleRanges[4].length);
		assertNotEquals(styleRanges[4].foreground, backgroundColor);

		assertEquals(31, styleRanges[5].start);
		assertEquals(11, styleRanges[5].length);
		assertNotEquals(styleRanges[5].foreground, backgroundColor);
	}

	private static final String SEMANTIC_TOKENS_FULL = "textDocument/semanticTokens/full";

	/**
	 * Whether the second keyword of {@link SemanticTokensTestUtil#keywordText} has a style of its own, which
	 * only the semantic tokens give it.
	 */
	private static boolean hasSemanticStyles(ITextViewer textViewer) {
		for (StyleRange styleRange : textViewer.getTextWidget().getStyleRanges()) {
			if (styleRange.start == 15 && styleRange.length == 4 && styleRange.foreground != null) {
				return true;
			}
		}
		return false;
	}

	private static SemanticTokens keywordSemanticTokens(MockLanguageServerFactory factory) {
		SemanticTokensTestUtil.setSemanticTokensLegend(List.of("keyword"), List.of("obsolete"), factory);
		final var semanticTokens = new SemanticTokens();
		semanticTokens.setData(SemanticTokensTestUtil.keywordSemanticTokens());
		return semanticTokens;
	}

	private LanguageServerWrapper wrapper() {
		final List<LanguageServerWrapper> wrappers = LanguageServiceAccessor.getStartedWrappers(project, null, false);
		assertEquals(1, wrappers.size());
		return wrappers.get(0);
	}

	@Test
	public void testRestartedServerIsAskedForTheTokens(MockLanguageServerFactory factory) throws CoreException {
		final SemanticTokens semanticTokens = keywordSemanticTokens(factory);
		factory.withConfiguration((idx, server) -> {
			if (idx > 0) {
				// only the restarted server has tokens
				server.getTextDocumentService().setSemanticTokens(semanticTokens);
			}
		});

		IFile file = TestUtils.createUniqueTestFile(project, "lsptm", SemanticTokensTestUtil.keywordText);
		ITextViewer textViewer = TestUtils.openTextViewer(file);
		TestUtils.waitForAndAssertCondition(5_000, () -> {
			return factory.requestMethods.containsValue(SEMANTIC_TOKENS_FULL);
		});
		DisplayHelper.sleep(shell.getDisplay(), 500);
		assertFalse(hasSemanticStyles(textViewer));

		wrapper().restart();

		TestUtils.waitForAndAssertCondition(5_000, () -> hasSemanticStyles(textViewer));
	}

	@Test
	public void testRestartThatCancelsTheInitialReconcileRepeatsIt(MockLanguageServerFactory factory) throws Exception {
		final SemanticTokens semanticTokens = keywordSemanticTokens(factory);
		final var starting = new CountDownLatch(1);
		final var proceed = new CountDownLatch(1);
		factory.withConfiguration((idx, server) -> {
			server.getTextDocumentService().setSemanticTokens(semanticTokens);
			if (idx == 0) {
				// the launch that the initial reconcile waits for, until the restart cancels both
				starting.countDown();
				try {
					proceed.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
		});

		IFile file = TestUtils.createUniqueTestFile(project, "lsptm", SemanticTokensTestUtil.keywordText);
		ITextViewer textViewer;
		try {
			textViewer = TestUtils.openTextViewer(file);
			assertTrue(starting.await(5, TimeUnit.SECONDS));
			DisplayHelper.sleep(shell.getDisplay(), 500); // the initial reconcile has asked by now
			wrapper().restart();
		} finally {
			proceed.countDown();
		}

		TestUtils.waitForAndAssertCondition(5_000, () -> hasSemanticStyles(textViewer));
	}
}
