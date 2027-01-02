package org.kireibpm.connectors.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.awaitility.Awaitility.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import java.io.File;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.kireibpm.connectors.rest.ConnectorTestToolkit.Output;
import org.bonitasoft.web.client.BonitaClient;
import org.bonitasoft.web.client.api.ArchivedProcessInstanceApi;
import org.bonitasoft.web.client.api.ProcessInstanceApi;
import org.bonitasoft.web.client.exception.NotFoundException;
import org.bonitasoft.web.client.model.ArchivedProcessInstance;
import org.bonitasoft.web.client.services.policies.OrganizationImportPolicy;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.ExternalResource;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit.WireMockRule;
import org.testcontainers.Testcontainers;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.head;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;

public class RestConnectorIT {

    private static final String REST_HEAD_DEF_VERSION = "1.2.0";
    private static final String REST_HEAD_DEF_ID = "kireibpm-rest-head";

    private static final String REST_GET_DEF_VERSION = "1.4.0";
    private static final String REST_GET_DEF_ID = "kireibpm-rest-get";

    private static final String REST_POST_DEF_VERSION = "1.5.0";
    private static final String REST_POST_DEF_ID = "kireibpm-rest-post";

    private static final String REST_FILE_POST_DEF_VERSION = "1.2.0";
    private static final String REST_FILE_POST_DEF_ID = "kireibpm-rest-file-post";

    private static final String REST_PUT_DEF_VERSION = "1.5.0";
    private static final String REST_PUT_DEF_ID = "kireibpm-rest-put";

    private static final String REST_FILE_PUT_DEF_VERSION = "1.2.0";
    private static final String REST_FILE_PUT_DEF_ID = "kireibpm-rest-file-put";

    private static final String REST_PATCH_DEF_VERSION = "1.1.0";
    private static final String REST_PATCH_DEF_ID = "kireibpm-rest-patch";

    private static final String REST_DELETE_DEF_VERSION = "1.4.0";
    private static final String REST_DELETE_DEF_ID = "kireibpm-rest-delete";

    private static final String OAUTH_AUTH_DEF_VERSION = "1.0.0";
    private static final String OAUTH_AUTH_DEF_ID = "kireibpm-oauth-auth";

    private static final String INTEGRATION_TEST_ACCESS_TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkludGVncmF0aW9uIFRlc3QiLCJpYXQiOjE1MTYyMzkwMjIsImV4cCI6OTk5OTk5OTk5OX0.integration_token";

    private static final Logger LOGGER = LoggerFactory.getLogger(RestConnectorIT.class);

    private static final String ARTIFACT_ID = "bonita-connector-rest";
    private static final String TEST_PASSWORD = "connector-test-only";
    private static final Network NETWORK = Network.newNetwork();
    public static WireMockRule wireMockServer = new WireMockRule(wireMockConfig().dynamicPort());

    private static final GenericContainer<?> POSTGRES = new GenericContainer<>(DockerImageName.parse("postgres:12.6"))
            .withNetwork(NETWORK)
            .withNetworkAliases("postgres")
            .withEnv("POSTGRES_PASSWORD", TEST_PASSWORD)
            .withCommand("postgres", "-c", "max_prepared_transactions=100")
            .withCopyToContainer(Transferable.of(
                    "CREATE ROLE bonitauser LOGIN PASSWORD '" + TEST_PASSWORD + "';\n"
                    + "CREATE ROLE businessuser LOGIN PASSWORD '" + TEST_PASSWORD + "';\n"
                    + "CREATE DATABASE bonitadb OWNER bonitauser;\n"
                    + "CREATE DATABASE businessdb OWNER businessuser;\n"), "/docker-entrypoint-initdb.d/kirei.sql")
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));

    public static GenericContainer<?> BONITA_CONTAINER = new GenericContainer<>(
            DockerImageName.parse("ghcr.io/kireibpm/kireibpm:2024.2a"))
                    .withNetwork(NETWORK)
                    .withEnv("DB_VENDOR", "postgres")
                    .withEnv("DB_HOST", "postgres")
                    .withEnv("DB_NAME", "bonitadb")
                    .withEnv("DB_USER", "bonitauser")
                    .withEnv("DB_PASS", TEST_PASSWORD)
                    .withEnv("BIZ_DB_NAME", "businessdb")
                    .withEnv("BIZ_DB_USER", "businessuser")
                    .withEnv("BIZ_DB_PASS", TEST_PASSWORD)
                    .withEnv("BONITA_RUNTIME_ADMIN_USERNAME", "install")
                    .withEnv("BONITA_RUNTIME_ADMIN_PASSWORD", TEST_PASSWORD)
                    .withEnv("PLATFORM_LOGIN", "platformAdmin")
                    .withEnv("PLATFORM_PASSWORD", TEST_PASSWORD)
                    .withExposedPorts(8080)
                    .waitingFor(Wait.forHttp("/bonita/login.jsp").forStatusCode(200)
                            .withStartupTimeout(Duration.ofMinutes(5)))
                    .withLogConsumer(new Slf4jLogConsumer(LOGGER));

    private static final ExternalResource EXPOSE_WIREMOCK = new ExternalResource() {
        @Override
        protected void before() {
            Testcontainers.exposeHostPorts(wireMockServer.port());
        }
    };

    @ClassRule
    public static TestRule resources = RuleChain.outerRule(NETWORK).around(POSTGRES)
            .around(wireMockServer).around(EXPOSE_WIREMOCK).around(BONITA_CONTAINER);

    @BeforeClass
    public static void installOrganization() {
        var client = BonitaClient
                .builder(String.format("http://%s:%s/bonita", BONITA_CONTAINER.getHost(),
                        BONITA_CONTAINER.getFirstMappedPort()))
                .build();
        client.login("install", TEST_PASSWORD);
        client.users().importOrganization(new File(RestConnectorIT.class.getResource("/ACME.xml").getFile()),
                OrganizationImportPolicy.IGNORE_DUPLICATES);
        client.logout();
    }

    private BonitaClient client;

    @Before
    public void login() {
        wireMockServer.stubFor(get(urlEqualTo("/todos/1")).willReturn(okJson(
                "{\"userId\":1,\"id\":1,\"title\":\"delectus aut autem\",\"completed\":false}")));
        wireMockServer.stubFor(head(urlEqualTo("/posts/1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")));
        wireMockServer.stubFor(post(urlMatching("/posts/?(1)?"))
                .willReturn(aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":101}")));
        wireMockServer.stubFor(put(urlEqualTo("/posts/1")).willReturn(okJson("{\"title\":\"updated\"}")));
        wireMockServer.stubFor(patch(urlEqualTo("/posts/1")).willReturn(okJson("{\"title\":\"updated\"}")));
        wireMockServer.stubFor(delete(urlEqualTo("/posts/1")).willReturn(ok()));
        client = BonitaClient
                .builder(String.format("http://%s:%s/bonita", BONITA_CONTAINER.getHost(),
                        BONITA_CONTAINER.getFirstMappedPort()))
                .build();
        client.login("install", TEST_PASSWORD);
    }

    @After
    public void logout() {
        client.logout();
        wireMockServer.resetAll();
    }

    @Test
    public void testRestGetConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/todos/1"));

        // Outputs
        Map<String, Output> outputsConnector = new HashMap<>();
        outputsConnector.put("resultRestGet", Output.create("bodyAsString", String.class.getName()));

        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_GET_DEF_ID, REST_GET_DEF_VERSION, inputsConnector,
                outputsConnector, ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);

        // Getting the result of the rest call.
        String resultRestGetResult = (String) ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "resultRestGet");
        assertNotNull(resultRestGetResult);

        ObjectMapper mapper = new ObjectMapper();
        var map = mapper.readValue(resultRestGetResult, Map.class);
        assertEquals(1, map.get("userId"));
        assertEquals(1, map.get("id"));
        assertEquals("delectus aut autem", map.get("title"));
        assertFalse((boolean) map.get("completed"));
    }

    @Test
    public void testRestHeadConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));

        // Outputs
        var connectorOuput = Map.ofEntries(entry("headerResult", Output.create("headers", Map.class.getName())),
                entry("statusResult", Output.create("status_code", Integer.class.getName())));

        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_HEAD_DEF_ID, REST_HEAD_DEF_VERSION, inputsConnector, connectorOuput,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);
        
        // Getting the results of the rest call.
        String status = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "statusResult");
        assertThat(Integer.parseInt(status)).isEqualTo(200);
        
        String headers = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "headerResult");
        assertNotNull(headers);
        assertThat(headers).containsIgnoringCase("Content-Type=application/json");
    }

    @Test
    public void testRestPostConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/"));
        inputsConnector.put("contentType", "application/json");
        inputsConnector.put("charset", "UTF-8");

        // Outputs
        var connectorOuput = Map.ofEntries(entry("response", Output.create("bodyAsString", String.class.getName())),
                entry("statusResult", Output.create("status_code", Integer.class.getName())));
        
        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_POST_DEF_ID, REST_POST_DEF_VERSION, inputsConnector, connectorOuput,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);
        
        String status = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "statusResult");
        assertThat(Integer.parseInt(status)).isEqualTo(201);
        String response = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "response");
        ObjectMapper mapper = new ObjectMapper();
        var map = mapper.readValue(response, Map.class);
        assertThat(map).containsExactly(entry("id", 101));
    }

    @Test
    public void testRestPutConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));
        inputsConnector.put("contentType", "application/json");
        inputsConnector.put("charset", "UTF-8");
        inputsConnector.put("body", "{ \"title\" : \"updated\"}");

        // Outputs
        var connectorOuput = Map.ofEntries(entry("statusResult", Output.create("status_code", Integer.class.getName())),
                entry("response", Output.create("bodyAsString", String.class.getName())));

        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_PUT_DEF_ID, REST_PUT_DEF_VERSION, inputsConnector, connectorOuput,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);
        
        String status = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "statusResult");
        assertThat(Integer.parseInt(status)).isEqualTo(200);
        var response = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "response");
        assertThat(response).contains("updated");
    }

    @Test
    public void testRestFilePutConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));
        inputsConnector.put("contentType", "application/json");
        inputsConnector.put("charset", "UTF-8");

        var outputs = Map.of("statusResult", Output.create("status_code", Integer.class.getName()));

        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_FILE_PUT_DEF_ID, REST_FILE_PUT_DEF_VERSION, inputsConnector, outputs,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);
        assertThat(ConnectorTestToolkit.getProcessVariableValue(client, processResponse.getCaseId(), "statusResult"))
                .isEqualTo("200");
    }

    @Test
    public void testRestPatchConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));
        inputsConnector.put("contentType", "application/json");
        inputsConnector.put("charset", "UTF-8");
        inputsConnector.put("body", "{ \"title\" : \"updated\"}");

        // Outputs
        var connectorOuput = Map.ofEntries(entry("statusResult", Output.create("status_code", Integer.class.getName())),
                entry("response", Output.create("bodyAsString", String.class.getName())));

        // Building process with connector
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_PATCH_DEF_ID, REST_PATCH_DEF_VERSION, inputsConnector, connectorOuput,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);

        String status = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "statusResult");
        assertThat(Integer.parseInt(status)).isEqualTo(200);
        var response = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "response");
        assertThat(response).contains("updated");
    }

    @Test
    public void testRestFilePostConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));
        inputsConnector.put("contentType", "application/json");
        inputsConnector.put("charset", "UTF-8");

        var outputs = Map.of("statusResult", Output.create("status_code", Integer.class.getName()));

        // Building process with connector 
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_FILE_POST_DEF_ID, REST_FILE_POST_DEF_VERSION, inputsConnector, outputs,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);
        assertThat(ConnectorTestToolkit.getProcessVariableValue(client, processResponse.getCaseId(), "statusResult"))
                .isEqualTo("201");
    }

    @Test
    public void testRestDeleteConnectorIntegration() throws Exception {
        // Inputs
        Map<String, String> inputsConnector = new HashMap<>();
        inputsConnector.put("url", wireMockUrl("/posts/1"));

        // Outputs
        var connectorOuput = Map.ofEntries(entry("statusResult", Output.create("status_code", Integer.class.getName())));


        // Building process with connector
        var barFile = ConnectorTestToolkit.buildConnectorToTest(REST_DELETE_DEF_ID, REST_DELETE_DEF_VERSION, inputsConnector, connectorOuput,
                ARTIFACT_ID);

        // Importing and launching the process contained in the business archive
        var processResponse = ConnectorTestToolkit.importAndLaunchProcess(barFile, client);

        // Wait until the process launched is started (and not failed)
        await().until(pollInstanceState(client, processResponse.getCaseId()), "started"::equals);

        String status = ConnectorTestToolkit.getProcessVariableValue(client,
                processResponse.getCaseId(), "statusResult");
        assertThat(Integer.parseInt(status)).isEqualTo(200);
    }

    private String wireMockUrl(String path) {
        return "http://host.testcontainers.internal:" + wireMockServer.port() + path;
    }

    private Callable<String> pollInstanceState(BonitaClient client, String id) {
        return () -> {
            try {
                var instance = client.get(ProcessInstanceApi.class).getProcessInstanceById(id, (String) null);
                return instance.getState().name().toLowerCase();
            } catch (NotFoundException e) {
                return getCompletedProcess(id).getState().name().toLowerCase();
            }
        };
    }

    private ArchivedProcessInstance getCompletedProcess(String id) {
        var archivedInstances = client.get(ArchivedProcessInstanceApi.class)
                .searchArchivedProcessInstances(
                        new ArchivedProcessInstanceApi.SearchArchivedProcessInstancesQueryParams()
                                .c(1)
                                .p(0)
                                .f(List.of("caller=any", "sourceObjectId=" + id)));
        if (!archivedInstances.isEmpty()) {
            return archivedInstances.get(0);
        }
        return null;
    }

}
