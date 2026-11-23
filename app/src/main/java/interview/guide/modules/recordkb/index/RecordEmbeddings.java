package interview.guide.modules.recordkb.index;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.LlmProviderRegistry.EmbeddingBinding;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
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
        throw new BusinessException(ErrorCode.AI_SERVICE_ERROR, "向量模型调用失败，请稍后重试", ex);
      }
      if (response == null || response.getResults() == null || response.getResults().size() != inputs.size()) {
        throw invalid("数量");
      }
      if (response.getMetadata() == null || !kb.getEmbeddingModel().equals(response.getMetadata().getModel())) {
        throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED, "模型返回的标识与知识库绑定不一致");
      }
      for (int i = 0; i < inputs.size(); i++) {
        var result = response.getResults().get(i);
        if (result == null || !Integer.valueOf(i).equals(result.getIndex())) {
          throw invalid("顺序");
        }
        float[] vector = result.getOutput();
        if (vector == null || vector.length != kb.getEmbeddingDimensions()) {
          throw invalid("维度");
        }
        float squaredNorm = 0;
        for (float value : vector) {
          if (!Float.isFinite(value)) {
            throw invalid("分量");
          }
          squaredNorm += value * value;
        }
        if (!(squaredNorm > 0) || !Float.isFinite(squaredNorm)) {
          throw invalid("长度");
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

  private BusinessException invalid(String field) {
    return new BusinessException(ErrorCode.AI_SERVICE_ERROR, "模型返回的向量" + field + "无效");
  }
}
