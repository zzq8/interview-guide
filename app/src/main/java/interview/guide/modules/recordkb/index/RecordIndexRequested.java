package interview.guide.modules.recordkb.index;

/** 在记录写入事务内发布，提交之后才允许消费者看到这个版本。 */
public record RecordIndexRequested(long kbId, long recordId, long version, long generation) {}
