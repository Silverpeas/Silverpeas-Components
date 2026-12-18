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
package org.silverpeas.components.discussion.web;

import java.util.List;
import org.silverpeas.components.discussion.service.DiscussionFileUpload;
import org.silverpeas.components.discussion.service.DiscussionImageUpload;
import org.silverpeas.components.discussion.service.DiscussionUploadSettings;
import org.silverpeas.core.util.file.FileItem;

/** Shared attachment decoding for the web form and the multipart REST endpoints. */
public record MessageUploads(List<DiscussionImageUpload> images, List<DiscussionFileUpload> files) {
  public static MessageUploads read(List<FileItem> parts, DiscussionUploadSettings.Limits limits) {
    var items = parts.stream().filter(file -> !file.isFormField()
        && (file.getSize() > 0 || file.getFileName() != null && !file.getFileName().isBlank()))
        .toList();
    var images = items.stream().filter(file -> "images".equals(file.getFieldName())).toList();
    var files = items.stream().filter(file -> "files".equals(file.getFieldName())).toList();
    if (images.size() > limits.getMaxImages() || files.size() > limits.getMaxFiles()) {
      throw new IllegalArgumentException("Too many attachments");
    }
    return new MessageUploads(
        images.stream().map(file -> DiscussionImageUpload.read(file, limits.getImageBytes())).toList(),
        files.stream().map(file -> DiscussionFileUpload.read(file, limits.getFileBytes())).toList());
  }
}
