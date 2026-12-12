package interview.guide.modules.recordkb;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.config.LlmProviderProperties;
import interview.guide.common.exception.GlobalExceptionHandler;
import interview.guide.modules.recordkb.controller.RecordKbController;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import interview.guide.modules.recordkb.service.RecordKbService;
import jakarta.persistence.EntityManagerFactory;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringJUnitConfig(SharedLibrariesHttpTest.Config.class)
class SharedLibrariesHttpTest {
  private static final String PATH = "/api/record-kbs";
  @Autowired RecordKbController controller;
  @Autowired LlmProviderProperties properties;
  private MockMvc api;

  @BeforeEach
  void setup() {
    api = MockMvcBuilders.standaloneSetup(controller)
        .setControllerAdvice(new GlobalExceptionHandler()).build();
    properties.setEmbeddingDimensions(1024);
  }

  @Test
  @DisplayName("两个工作区会话可共享同名库、修改并删除指定空库")
  void sharedCrud() throws Exception {
    var a = new MockHttpSession();
    var b = new MockHttpSession();
    String body = "{\"name\":\"  并发  \",\"description\":\"   \"}";
    long first = create(a, body);
    long second = create(a, body);
    api.perform(get(PATH).session(b).param("size", "1"))
        .andExpect(jsonPath("$.data.items[0].kbId").value(second))
        .andExpect(jsonPath("$.data.items[0].name").value("并发"));
    api.perform(put(PATH + "/" + first).session(b).contentType("application/json")
        .content("{\"name\":\"线程\",\"description\":\"备注\"}"))
        .andExpect(jsonPath("$.code").value(200));
    api.perform(get(PATH + "/" + first).session(a))
        .andExpect(jsonPath("$.data.description").value("备注"));
    api.perform(delete(PATH + "/" + first).session(a)).andExpect(jsonPath("$.code").value(200));
    api.perform(get(PATH + "/" + first).session(b)).andExpect(jsonPath("$.code").value(404));
    api.perform(get(PATH + "/" + second).session(b)).andExpect(jsonPath("$.code").value(200));
  }

  private long create(MockHttpSession session, String body) throws Exception {
    String json = api.perform(post(PATH).session(session).contentType("application/json").content(body))
        .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
        .andExpect(jsonPath("$.data.description").isEmpty())
        .andExpect(jsonPath("$.data.recordCount").value(0))
        .andExpect(jsonPath("$.data.statusCounts.PENDING").value(0))
        .andExpect(jsonPath("$.data.statusCounts.PROCESSING").value(0))
        .andExpect(jsonPath("$.data.statusCounts.READY").value(0))
        .andExpect(jsonPath("$.data.statusCounts.FAILED").value(0))
        .andReturn().getResponse().getContentAsString();
    return ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.data.kbId")).longValue();
  }

  @Test
  @DisplayName("告知无效输入、非法分页及无效模型配置且管理操作仍可读")
  void inputAndConfigErrors() throws Exception {
    api.perform(get(PATH)).andExpect(jsonPath("$.data.page").value(0))
        .andExpect(jsonPath("$.data.size").value(20));
    api.perform(get(PATH).param("page", "2147483647").param("size", "100"))
        .andExpect(jsonPath("$.data.items").isEmpty());
    for (String invalid : new String[]{"0", "101", "abc", ""}) {
      api.perform(get(PATH).param("size", invalid)).andExpect(jsonPath("$.code").value(400));
    }
    api.perform(get(PATH).param("page", "-1")).andExpect(jsonPath("$.code").value(400));
    api.perform(post(PATH).contentType("application/json").content("{\"name\":\"  \"}"))
        .andExpect(jsonPath("$.code").value(400));
    properties.setEmbeddingDimensions(768);
    api.perform(post(PATH).contentType("application/json").content("{\"name\":\"维度错误\"}"))
        .andExpect(jsonPath("$.code").value(11004));
    properties.setDefaultEmbeddingProvider("missing");
    try {
      api.perform(post(PATH).contentType("application/json").content("{\"name\":\"配置缺失\"}"))
          .andExpect(jsonPath("$.code").value(11004));
      api.perform(get(PATH)).andExpect(jsonPath("$.code").value(200));
    } finally {
      properties.setDefaultEmbeddingProvider(null);
    }
  }

  @Configuration
  @EnableTransactionManagement
  @EnableJpaRepositories(basePackageClasses = RecordKbRepository.class)
  @Import({RecordKbController.class, RecordKbService.class})
  static class Config {
    @Bean(initMethod = "start", destroyMethod = "stop")
    GenericContainer<?> postgres() {
      return new GenericContainer<>(DockerImageName.parse("pgvector/pgvector:pg16"))
          .withEnv("POSTGRES_PASSWORD", "fixture")
          .withExposedPorts(5432)
          .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));
    }
    @Bean DataSource dataSource(GenericContainer<?> postgres) {
      var ds = new DriverManagerDataSource("jdbc:postgresql://" + postgres.getHost() + ":"
          + postgres.getMappedPort(5432) + "/postgres", "postgres", "fixture");
      Flyway.configure().dataSource(ds).target("20260906").load().migrate();
      Flyway.configure().dataSource(ds).load().migrate();
      return ds;
    }
    @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
      var factory = new LocalContainerEntityManagerFactoryBean();
      factory.setDataSource(ds);
      factory.setPackagesToScan(RecordKbEntity.class.getPackageName());
      factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
      factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
      return factory;
    }
    @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) {
      return new JpaTransactionManager(emf);
    }
    @Bean LlmProviderProperties properties() {
      var p = new LlmProviderProperties();
      var provider = new LlmProviderProperties.ProviderConfig();
      provider.setBaseUrl("https://example.invalid/v1");
      provider.setApiKey("local-fixture");
      provider.setEmbeddingModel("text-embedding-v3");
      p.setProviders(Map.of("dashscope", provider));
      return p;
    }
    @Bean LlmProviderRegistry registry(LlmProviderProperties p) {
      return new LlmProviderRegistry(p, null, null, null);
    }
  }
}
