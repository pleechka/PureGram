#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// Hex of «address|SHA-256 of the certificate|creators' ids», see server/stats/README.md. Empty: no counter.
NSString *PGUsageServerSetting(void);

NS_ASSUME_NONNULL_END
