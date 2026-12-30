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
 * FLOSS exception.  You should have received a copy of the text describing
 * the FLOSS exception, and it is also available here:
 * "https://www.silverpeas.org/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.silverpeas.components.test.integration;

import org.jboss.arquillian.container.test.api.RunAsClient;
import org.junit.jupiter.api.Test;
import org.silverpeas.core.admin.component.model.WAComponent;
import org.silverpeas.core.test.integration.IntegrationTest;
import org.silverpeas.core.test.integration.MavenBuild;
import org.silverpeas.core.test.integration.data.Database;
import org.silverpeas.core.test.integration.data.ProductionDatabaseScripts;
import org.silverpeas.core.test.integration.data.SqlScript;
import org.silverpeas.core.test.integration.suite.SuiteDeploymentController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

/**
 * Checks the deployment of all the components with Silverpeas Core for the integration tests: a
 * single archive for all the tests, in which every component of the build is registered and on a
 * database having the whole production schema of Silverpeas and of the components.
 *
 * @author mmoquillon
 */
@IntegrationTest
class ComponentsSuiteDeploymentIT {

  private static final Pattern TABLE_CREATION =
      Pattern.compile("^\\s*create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?\"?(\\w+)",
          Pattern.CASE_INSENSITIVE);
  /**
   * The variables of the production scripts, only used by the reference data and not by the
   * schema.
   */
  private static final Map<String, String> INSTALLATION_VARIABLES = Map.of(
      "SILVERPEAS_ADMIN_NAME", "Administrateur",
      "SILVERPEAS_ADMIN_LOGIN", "admin",
      "SILVERPEAS_ADMIN_PASSWORD", "admin",
      "SILVERPEAS_ADMIN_EMAIL", "admin@localhost",
      "SERVER_URL", "http://localhost:8000");

  @Test
  @RunAsClient
  void onlyOneArchiveIsDeployedForAllTheTestClasses() {
    assertThat(SuiteDeploymentController.getDeploymentCount(), is(1));
  }

  @Test
  void everyComponentOfTheBuildIsRegistered() throws IOException {
    List<String> components = getComponentsOfTheBuild();
    assertThat(components, hasItems("kmelia", "quickinfo", "gallery", "community"));
    List<String> unregistered = components.stream()
        .filter(name -> WAComponent.getByName(name).isEmpty())
        .toList();
    assertThat(unregistered, is(empty()));
  }

  @Test
  void everyTableOfTheProductionSchemaIsCreated() throws SQLException {
    Set<String> expected = getTablesOfTheProductionSchema();
    assertThat(expected, hasItems("SC_QUICKINFO_NEWS", "SC_GALLERY_MEDIA", "SC_COMMUNITY"));
    Set<String> missing = new HashSet<>(expected);
    missing.removeAll(getTablesInTheDatabase());
    assertThat(missing, is(empty()));
  }

  /**
   * The components of the build are the ones whose descriptor is put in the Silverpeas home of the
   * tests, from the configuration of each component.
   */
  private static List<String> getComponentsOfTheBuild() throws IOException {
    Path descriptors = MavenBuild.getTestResourcesDirectory().resolve("xmlcomponents");
    try (Stream<Path> files = Files.list(descriptors)) {
      return files.map(f -> f.getFileName().toString())
          .filter(name -> name.endsWith(".xml"))
          .map(name -> name.substring(0, name.length() - ".xml".length()))
          .sorted()
          .toList();
    }
  }

  private static Set<String> getTablesOfTheProductionSchema() {
    Path migrations = MavenBuild.getBuildDirectory().resolve("migrations");
    return ProductionDatabaseScripts.from(migrations, INSTALLATION_VARIABLES)
        .getSchemaScripts()
        .stream()
        .map(SqlScript::statements)
        .flatMap(List::stream)
        .map(ComponentsSuiteDeploymentIT::getCreatedTable)
        .flatMap(Optional::stream)
        .collect(HashSet::new, Set::add, Set::addAll);
  }

  private static Optional<String> getCreatedTable(String statement) {
    Matcher matcher = TABLE_CREATION.matcher(statement);
    return matcher.find() ? Optional.of(matcher.group(1).toUpperCase(Locale.ROOT)) :
        Optional.empty();
  }

  private static Set<String> getTablesInTheDatabase() throws SQLException {
    Set<String> tables = new HashSet<>();
    try (Connection connection = Database.openConnection();
         ResultSet result = connection.getMetaData()
             .getTables(null, null, "%", new String[]{"TABLE"})) {
      while (result.next()) {
        tables.add(result.getString("TABLE_NAME").toUpperCase(Locale.ROOT));
      }
    }
    return tables;
  }
}
