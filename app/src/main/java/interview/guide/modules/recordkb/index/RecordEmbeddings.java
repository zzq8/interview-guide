package interview.guide.modules.recordkb.index;

import com.openai.errors.OpenAIServiceException;
import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.LlmProviderRegistry.EmbeddingBinding;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RecordEmbeddings {
  private static final int MAX_BATCH_SIZE = 10;
  private final LlmProviderRegistry providers;

  public List<float[]> encode(RecordKbEntity kb, List<String> texts) {
    var model = providers.getBoundEmbeddingModel(binding(kb));
    List<float[]> vectors = new ArrayList<>(texts.size());
    for (int start = 0; start < texts.size(); start += MAX_BATCH_SIZE) {
      var inputs = texts.subList(start, Math.min(start + MAX_BATCH_SIZE, texts.size()));
      EmbeddingResponse response;
      try {
        response = model.call(new EmbeddingRequest(inputs, null));
      } catch (RuntimeException ex) {
        throw modelFailure(ex);
      }
      if (response == null || response.getResults() == null || response.getResults().size() != inputs.size()) {
        throw new InvalidEmbeddingResponse("数量");
      }
      if (response.getMetadata() == null || !kb.getEmbeddingModel().equals(response.getMetadata().getModel())) {
        throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED, "模型返回的标识与知识库绑定不一致");
      }
      for (int i = 0; i < inputs.size(); i++) {
        var result = response.getResults().get(i);
        if (result == null || !Integer.valueOf(i).equals(result.getIndex())) {
          throw new InvalidEmbeddingResponse("顺序");
        }
        float[] vector = result.getOutput();
        if (vector == null || vector.length != kb.getEmbeddingDimensions()) {
          throw new InvalidEmbeddingResponse("维度");
        }
        float squaredNorm = 0;
        for (float value : vector) {
          if (!Float.isFinite(value)) {
            throw new InvalidEmbeddingResponse("分量");
          }
          squaredNorm += value * value;
        }
        if (!(squaredNorm > 0) || !Float.isFinite(squaredNorm)) {
          throw new InvalidEmbeddingResponse("长度");
        }
        vectors.add(vector);
      }
    }
    return vectors;
  }

  public void lockBindingForPublication(RecordKbEntity kb) {
    providers.lockEmbeddingBindingForPublication(binding(kb));
  }

  private EmbeddingBinding binding(RecordKbEntity kb) {
    if (!"record-kb-v1".equals(kb.getTemplateVersion()) || kb.getEmbeddingDimensions() != 1024) {
      throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED, "知识库的向量模板或维度不受支持");
    }
    return new EmbeddingBinding(kb.getProviderId(), kb.getEmbeddingModel(), kb.getEmbeddingDimensions());
  }

  private BusinessException modelFailure(RuntimeException ex) {
    for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
      if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
        return new BusinessException(ErrorCode.AI_SERVICE_TIMEOUT, "向量模型请求超时", ex);
      }
      if (cause instanceof OpenAIServiceException api) {
        int status = api.statusCode();
        if (status == 401 || status == 403) {
          return new BusinessException(ErrorCode.AI_API_KEY_INVALID, "向量模型认证或权限不足，请检查供应商配置", ex);
        }
        if (status == 429) {
          return new BusinessException(ErrorCode.AI_RATE_LIMIT_EXCEEDED, "向量模型请求被限流", ex);
        }
        if (status >= 400 && status < 500 && status != 408 && status != 409) {
          return new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED,
              "向量模型拒绝请求（HTTP " + status + "），请核对模型配置与输入", ex);
        }
        return new BusinessException(ErrorCode.AI_SERVICE_ERROR, "向量模型调用失败（HTTP " + status + "）", ex);
      }
    }
    return new BusinessException(ErrorCode.AI_SERVICE_ERROR, "向量模型调用失败，请检查供应商服务", ex);
  }

  static final class InvalidEmbeddingResponse extends BusinessException {
    InvalidEmbeddingResponse(String field) {
      super(ErrorCode.AI_SERVICE_ERROR, "模型返回的向量" + field + "无效");
    }
  }
}
