/*
 * Copyright (C) 2000 - 2026 Silverpeas
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * As a special exception to the terms and conditions of version 3.0 of
 * the GPL, you may redistribute this Program in connection with Free/Libre
 * Open Source Software ("FLOSS") applications as described in Silverpeas's
 * FLOSS exception. You should have received a copy of the text describing
 * the FLOSS exception, and it is also available here:
 * "http://www.silverpeas.org/docs/core/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.silverpeas.components.discussion.control;

import org.silverpeas.core.clipboard.ClipboardSelection;
import org.silverpeas.core.clipboard.SilverpeasKeyData;
import org.silverpeas.core.index.indexing.model.IndexEntry;
import org.silverpeas.core.index.indexing.model.IndexEntryKey;

final class DiscussionChannelSelection extends ClipboardSelection {
  private static final long serialVersionUID = 1L;
  private final SilverpeasKeyData data;

  DiscussionChannelSelection(String id, String instanceId, String title, String link) {
    data = new SilverpeasKeyData(id, instanceId);
    data.setType("DiscussionChannel");
    data.setTitle(title);
    data.setLink(link);
  }

  @Override
  protected IndexEntry getIndexEntry() {
    var entry = new IndexEntry(new IndexEntryKey(data.getComponentInstanceId(), data.getType(), data.getId()));
    entry.setTitle(data.getTitle());
    return entry;
  }

  @Override
  protected SilverpeasKeyData getKeyData() {
    return data;
  }
}
