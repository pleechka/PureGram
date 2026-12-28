#import <PGCallFrameBridge/PGCallFrameBridge.h>

#import <os/lock.h>

static os_unfair_lock pgCallFrameLock = OS_UNFAIR_LOCK_INIT;
static PGCallFrameProcessorBlock pgCallFrameProcessor = nil;

@implementation PGCallFrameBridge

+ (void)setProcessor:(PGCallFrameProcessorBlock _Nullable)processor {
    PGCallFrameProcessorBlock copied = [processor copy];
    os_unfair_lock_lock(&pgCallFrameLock);
    pgCallFrameProcessor = copied;
    os_unfair_lock_unlock(&pgCallFrameLock);
}

+ (BOOL)hasProcessor {
    os_unfair_lock_lock(&pgCallFrameLock);
    BOOL result = pgCallFrameProcessor != nil;
    os_unfair_lock_unlock(&pgCallFrameLock);
    return result;
}

+ (CVPixelBufferRef _Nullable)copyProcessedPixelBuffer:(CVPixelBufferRef)pixelBuffer isFrontCamera:(BOOL)isFrontCamera rotation:(int)rotation {
    os_unfair_lock_lock(&pgCallFrameLock);
    PGCallFrameProcessorBlock processor = pgCallFrameProcessor;
    os_unfair_lock_unlock(&pgCallFrameLock);
    if (processor == nil) {
        return NULL;
    }
    CVPixelBufferRef result = processor(pixelBuffer, isFrontCamera, rotation);
    if (result == NULL) {
        return NULL;
    }
    if (CVPixelBufferGetWidth(result) != CVPixelBufferGetWidth(pixelBuffer) || CVPixelBufferGetHeight(result) != CVPixelBufferGetHeight(pixelBuffer) || CVPixelBufferGetPixelFormatType(result) != CVPixelBufferGetPixelFormatType(pixelBuffer)) {
        CVPixelBufferRelease(result);
        return NULL;
    }
    return result;
}

@end
