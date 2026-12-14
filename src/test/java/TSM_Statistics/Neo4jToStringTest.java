package TSM_Statistics;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.neo4j.harness.Neo4j;
import org.neo4j.harness.Neo4jBuilders;
import java.util.List;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;


 @TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class Neo4jToStringTest {

    private Neo4j embeddedDatabaseServer;

    @BeforeAll
    void initializeNeo4j() {
        this.embeddedDatabaseServer = Neo4jBuilders.newInProcessBuilder()
                .withDisabledServer()
                .withFunction(Neo4jToString.class)
                .build();
    }

    @AfterAll
    void closeNeo4j() {
        this.embeddedDatabaseServer.close();
    }

    @Test
    void stringTest() {

        // This is in a try-block, to make sure we close the driver after the test
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = """
CREATE (n:TestLabel:Test2 {firstproperty: 'hello world', secondproperty: 0, thirdproperty: 42.69})-[rel:LAB {is_useful: FALSE}]->(m:otherLabel)
WITH n, rel, m
MATCH p = (n)-[rel]->(m)
WITH TSM_Statistics.toString(n) as n, TSM_Statistics.toString(m) as m, TSM_Statistics.toString(rel) as rel, TSM_Statistics.toString(p) as p
RETURN n, m, rel, p""";;

            List<String> expected_results = Arrays.asList(
                "\\((:TestLabel:Test2|:Test2:TestLabel)\\s\\{(?=[^{}]*\\bfirstproperty\\b:\\s'hello world')(?=[^{}]*\\bsecondproperty\\b:\\s0(?![\\d.]))(?=[^{}]*\\bthirdproperty\\b:\\s42\\.69(?![\\d.]))(?=(?:[^{},]*,){2}[^{},]*\\})[^{}]*\\}\\)",
                "\\(:otherLabel\\)",
                "\\[:LAB \\{is_useful: false\\}\\]",
                "\\((:TestLabel:Test2|:Test2:TestLabel)\\s\\{(?=[^{}]*\\bfirstproperty\\b:\\s'hello world')(?=[^{}]*\\bsecondproperty\\b:\\s0(?![\\d.]))(?=[^{}]*\\bthirdproperty\\b:\\s42\\.69(?![\\d.]))(?=(?:[^{},]*,){2}[^{},]*\\})[^{}]*\\}\\)-\\[:LAB \\{is_useful: false\\}\\]->\\(:otherLabel\\)");

            // When
            org.neo4j.driver.Record result = session.run(query).single();

            // Then
            for(int i = 0; i < expected_results.size(); i++){
                assertThat(result.get(i).asString()).isExactlyInstanceOf(String.class);
                assertThat(result.get(i).asString()).matches(expected_results.get(i));
            }
        }
    }

    @Test
    void nonEntityValuesReturnEmptyString() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = """
RETURN TSM_Statistics.toString(42) AS i,
       TSM_Statistics.toString('some text') AS s,
       TSM_Statistics.toString(true) AS b,
       TSM_Statistics.toString([1, 2, 3]) AS l,
       TSM_Statistics.toString({sample: 'value'}) AS m""";

            org.neo4j.driver.Record result = session.run(query).single();

            for(int i = 0; i < result.size(); i++){
                assertThat(result.get(i).asString()).isEqualTo("");
            }
        }
    }

    @Test
    void bareNodeRendersEmptyParentheses() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = "CREATE (n) RETURN TSM_Statistics.toString(n) AS s";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString()).isEqualTo("()");
        }
    }

    @Test
    void nodeWithoutLabelsButWithProperty() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = "CREATE (n {only: 'one'}) RETURN TSM_Statistics.toString(n) AS s";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString()).isEqualTo("( {only: 'one'})");
        }
    }

    @Test
    void multiLabelNodeWithoutPropertiesRendersLabelsInAnyOrder() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = "CREATE (n:First:Second) RETURN TSM_Statistics.toString(n) AS s";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString()).matches("\\(:First:Second\\)|\\(:Second:First\\)");
        }
    }

    @Test
    void relationshipWithoutPropertiesRendersBareType() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = "CREATE (a)-[r:NOTHING]->(b) RETURN TSM_Statistics.toString(r) AS s";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString()).isEqualTo("[:NOTHING]");
        }
    }

    @Test
    void relationshipWithMultiplePropertiesRendersThemInAnyOrder() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = "CREATE (a)-[r:CONNECTS {alpha: 'x', beta: 1, gamma: -2.5}]->(b) RETURN TSM_Statistics.toString(r) AS s";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString()).matches(
                "\\[:CONNECTS\\s\\{(?=[^{}]*\\balpha\\b:\\s'x')(?=[^{}]*\\bbeta\\b:\\s1(?![\\d.]))(?=[^{}]*\\bgamma\\b:\\s-2\\.5(?![\\d.]))(?=(?:[^{},]*,){2}[^{},]*\\})[^{}]*\\}\\]");
        }
    }

    @Test
    void twoHopPathVisitingTheSameNodeTwice() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = """
CREATE (a:Cyc)-[r1:LOOP_ONE]->(b:Cyc2)-[r2:LOOP_TWO]->(a)
WITH a, b, r1, r2
MATCH p = (a)-[r1]->(b)-[r2]->(a)
RETURN TSM_Statistics.toString(p) AS s""";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString())
                .isEqualTo("(:Cyc)-[:LOOP_ONE]->(:Cyc2)-[:LOOP_TWO]->(:Cyc)");
        }
    }

    @Test
    void mixedDirectionTwoHopPathRendersBothArrowStyles() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = """
CREATE (a:Source {name: 'begin'})-[r1:FORWARD {weight: 1}]->(b:Midpoint {name: 'middle'})<-[r2:BACKWARD {weight: 2}]-(c:Target {name: 'end'})
WITH a, b, c, r1, r2
MATCH p = (a)-[r1]->(b)<-[r2]-(c)
RETURN TSM_Statistics.toString(p) AS s""";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("s").asString())
                .isEqualTo("(:Source {name: 'begin'})-[:FORWARD {weight: 1}]->(:Midpoint {name: 'middle'})<-[:BACKWARD {weight: 2}]-(:Target {name: 'end'})");
        }
    }

    @Test
    void listValuedPropertiesRenderAsCypherLists() {
        try(Driver driver = GraphDatabase.driver(embeddedDatabaseServer.boltURI()); Session session = driver.session()) {
            String query = """
CREATE (n:Lists {ints: [1, 2, 3], floats: [0.5, -2.5], bools: [true, false], strings: ['a', 'b']})-[r:REL {weights: [10, 20]}]->(m:Lists2)
RETURN TSM_Statistics.toString(n) AS n, TSM_Statistics.toString(r) AS r""";

            org.neo4j.driver.Record result = session.run(query).single();

            assertThat(result.get("n").asString()).matches(
                "\\(:Lists\\s\\{(?=[^{}]*\\bints\\b:\\s\\[1, 2, 3\\])(?=[^{}]*\\bfloats\\b:\\s\\[0\\.5, -2\\.5\\])(?=[^{}]*\\bbools\\b:\\s\\[true, false\\])(?=[^{}]*\\bstrings\\b:\\s\\['a', 'b'\\])(?=(?:[^{},]*,){8}[^{},]*\\})[^{}]*\\}\\)");
            assertThat(result.get("r").asString()).isEqualTo("[:REL {weights: [10, 20]}]");
        }
    }
}
