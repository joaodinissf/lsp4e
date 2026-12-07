/*******************************************************************************
 * Copyright (c) 2026 Avaloq Group AG.
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Avaloq Group AG - initial implementation
 *******************************************************************************/
package org.eclipse.lsp4e.internal;

import java.net.URI;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import org.eclipse.core.runtime.SafeRunner;
import org.eclipse.jface.text.IDocument;
import org.eclipse.lsp4e.LSPEclipseUtils;
import org.eclipse.lsp4e.LanguageServerWrapper;
import org.eclipse.lsp4e.LanguageServersRegistry;

/**
 * Tells the features of the open editors that a language server is initialized again after it was
 * stopped or restarted. What they asked the server before is lost then: the requests that were not
 * answered yet are cancelled, and the new server can have other capabilities.
 * <p>
 * The first start of a server is not notified, as nothing was asked before it.
 */
public final class ServerRestartNotifier {

	private static final Set<Consumer<LanguageServerWrapper>> LISTENERS = new CopyOnWriteArraySet<>();

	private ServerRestartNotifier() {
		// this class shouldn't be instantiated
	}

	/**
	 * Adds a listener that is called, on a background thread, with each server that is initialized
	 * again. It has to be removed when its owner is disposed.
	 */
	public static void addListener(Consumer<LanguageServerWrapper> listener) {
		LISTENERS.add(listener);
	}

	public static void removeListener(Consumer<LanguageServerWrapper> listener) {
		LISTENERS.remove(listener);
	}

	/** Called by the server wrapper once it is initialized again. */
	public static void serverRestarted(LanguageServerWrapper wrapper) {
		for (final Consumer<LanguageServerWrapper> listener : LISTENERS) {
			SafeRunner.run(() -> listener.accept(wrapper));
		}
	}

	/** Returns whether the server is one for the document, so that its restart matters to it. */
	public static boolean isServerFor(LanguageServerWrapper wrapper, IDocument document) {
		final URI uri = LSPEclipseUtils.toUri(document);
		return uri != null && (wrapper.isConnectedTo(uri)
				|| LanguageServersRegistry.getInstance().matches(document, wrapper.serverDefinition)
						&& wrapper.canOperate(document));
	}
}
