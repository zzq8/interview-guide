package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import lombok.Getter;

@Getter
public class RecordFieldException extends BusinessException {
  private final String field;

  public RecordFieldException(String field, String message) {
    super(ErrorCode.BAD_REQUEST, message);
    this.field = field;
  }
}
