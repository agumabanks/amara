"""Review-stage asset policy. Not wired to the installed posting workflow.

Evidence fields must come from catalogue verification or human image inspection;
this selector does not claim to inspect image semantics from metadata alone.
"""
from dataclasses import dataclass

@dataclass(frozen=True)
class Evidence:
    offering: str
    title_verified: bool
    photos_verified: int = 0
    contextual_photo: bool = False
    detail_photos: int = 0
    annotated_detail_verified: bool = False
    crop_long_edge_px: int = 0
    service_facts_verified: bool = False
    source_conflict: bool = False

def select(e: Evidence):
    if not e.title_verified or e.source_conflict:
        return {'state':'REVIEW_REQUIRED','reason':'Resolve the offering identity or image/copy conflict.'}
    if e.offering == 'SERVICE':
        if not e.service_facts_verified:
            return {'state':'REVIEW_REQUIRED','reason':'Verify the service scope before designing.'}
        return {'state':'DESIGN','composition':'service-typography','motion':'type-reveal',
                'proof':'Verified scope only; no invented customer/project photograph.'}
    if e.photos_verified < 1:
        return {'state':'REVIEW_REQUIRED','reason':'A physical item needs an identifying photograph.',
                'shot':'One sharp, evenly lit view of the complete item; retain its actual colour and contents.'}
    if e.photos_verified > 1 and e.detail_photos:
        return {'state':'DESIGN','composition':'hero-and-detail','motion':'clean-cut-detail-sequence'}
    if e.contextual_photo:
        return {'state':'DESIGN','composition':'context-led-editorial','motion':'deliberate-cut-or-reveal'}
    if e.annotated_detail_verified and e.crop_long_edge_px >= 320:
        return {'state':'DESIGN','composition':'annotated-product','motion':'draw-point-settle'}
    return {'state':'DESIGN','composition':'single-product-portrait','motion':'restrained-photo-reveal',
            'limit':'Keep the complete item visible; do not imply an unphotographed product result.'}

def review_matrix():
    return {
        'single boxed photo':select(Evidence('PRODUCT',True,1)),
        'strong contextual photo':select(Evidence('PRODUCT',True,1,contextual_photo=True)),
        'several real detail shots':select(Evidence('PRODUCT',True,3,detail_photos=2)),
        'service without credible photo':select(Evidence('SERVICE',True,service_facts_verified=True)),
        'physical item without usable photo':select(Evidence('PRODUCT',True)),
        'conflicting image and product title':select(Evidence('PRODUCT',True,1,source_conflict=True)),
    }

if __name__ == '__main__':
    import json
    print(json.dumps(review_matrix(),indent=2))
